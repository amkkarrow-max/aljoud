package com.aljoud.tiles;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

public class MainActivity extends android.app.Activity {
    private static final String PREFS = "aljoud_tile_preferences";
    private final String[] tileLabels = {
            "60 × 60 سم",
            "80 × 80 سم",
            "60 × 120 سم",
            "120 × 120 سم",
            "100 × 100 سم",
            "75 × 150 سم"
    };
    private final double[] tileWidthsCm = {60, 80, 60, 120, 100, 75};
    private final double[] tileLengthsCm = {60, 80, 120, 120, 100, 150};
    private final double[] defaultWaste = {8, 10, 12, 15, 12, 15};

    private EditText apartmentArea, bathroomArea, nicheCount, wastePercent;
    private EditText tilesPerBox, pricePerSquareMeter;
    private Spinner tileSizeSpinner;
    private TextView areaWarning;
    private TextView apartmentTiles, bathroomTiles, nicheTiles, totalTiles;
    private TextView baseWaste, nicheWaste, totalBathroomWaste, totalBoxes, totalCost;
    private boolean loadingSavedValues;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        setupTileSpinner();
        setupTextWatchers();
        loadSavedValues();
        setupButtons();
        calculate();
    }

    private void bindViews() {
        apartmentArea = findViewById(R.id.apartmentArea);
        bathroomArea = findViewById(R.id.bathroomArea);
        nicheCount = findViewById(R.id.nicheCount);
        wastePercent = findViewById(R.id.wastePercent);
        tilesPerBox = findViewById(R.id.tilesPerBox);
        pricePerSquareMeter = findViewById(R.id.pricePerSquareMeter);
        tileSizeSpinner = findViewById(R.id.tileSizeSpinner);
        areaWarning = findViewById(R.id.areaWarning);
        apartmentTiles = findViewById(R.id.apartmentTiles);
        bathroomTiles = findViewById(R.id.bathroomTiles);
        nicheTiles = findViewById(R.id.nicheTiles);
        totalTiles = findViewById(R.id.totalTiles);
        baseWaste = findViewById(R.id.baseWaste);
        nicheWaste = findViewById(R.id.nicheWaste);
        totalBathroomWaste = findViewById(R.id.totalBathroomWaste);
        totalBoxes = findViewById(R.id.totalBoxes);
        totalCost = findViewById(R.id.totalCost);
    }

    private void setupTileSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, tileLabels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        tileSizeSpinner.setAdapter(adapter);
        tileSizeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!loadingSavedValues) {
                    wastePercent.setText(formatNumber(defaultWaste[position]));
                }
                calculate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void setupTextWatchers() {
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                calculate();
                saveValues();
            }
        };
        apartmentArea.addTextChangedListener(watcher);
        bathroomArea.addTextChangedListener(watcher);
        nicheCount.addTextChangedListener(watcher);
        wastePercent.addTextChangedListener(watcher);
        tilesPerBox.addTextChangedListener(watcher);
        pricePerSquareMeter.addTextChangedListener(watcher);
    }

    private void setupButtons() {
        findViewById(R.id.resetButton).setOnClickListener(v -> resetValues());
        findViewById(R.id.printButton).setOnClickListener(v -> printResults());
    }

    private void calculate() {
        double apartment = parseDouble(apartmentArea);
        double bathroom = parseDouble(bathroomArea);
        int niches = parseInt(nicheCount);
        double waste = parseDouble(wastePercent);
        int perBox = parseInt(tilesPerBox);
        double price = parseDouble(pricePerSquareMeter);
        int tileIndex = tileSizeSpinner.getSelectedItemPosition();

        if (bathroom > apartment && apartment > 0) {
            areaWarning.setText("تنبيه: مساحة الحمامات أكبر من مساحة الشقة");
            areaWarning.setVisibility(View.VISIBLE);
        } else {
            areaWarning.setVisibility(View.GONE);
        }

        if (apartment <= 0 || tileIndex < 0) {
            clearResults();
            return;
        }
        if (bathroom < 0) bathroom = 0;
        if (niches < 0) niches = 0;
        if (waste < 0) waste = 0;

        double apartmentNet = Math.max(0, apartment - bathroom);
        double tileArea = (tileWidthsCm[tileIndex] / 100.0)
                * (tileLengthsCm[tileIndex] / 100.0);
        double nicheWastePercent = niches * 5.0;
        double bathroomWastePercent = waste + nicheWastePercent;

        long apartmentTileQuantity = ceilPositive((apartmentNet / tileArea) * (1 + waste / 100.0));
        long bathroomTileQuantity = ceilPositive((bathroom / tileArea) * (1 + waste / 100.0));
        long nicheTileQuantity = ceilPositive((bathroom / tileArea) * (nicheWastePercent / 100.0));
        long totalTileQuantity = apartmentTileQuantity + bathroomTileQuantity + nicheTileQuantity;
        long boxQuantity = perBox > 0 ? (long) Math.ceil((double) totalTileQuantity / perBox) : 0;

        double apartmentCostArea = apartmentNet * (1 + waste / 100.0);
        double bathroomCostArea = bathroom * (1 + bathroomWastePercent / 100.0);
        double estimatedCost = (apartmentCostArea + bathroomCostArea) * price;

        apartmentTiles.setText("كمية بلاط الشقة مع الهدر: " + formatInteger(apartmentTileQuantity) + " بلاطة");
        bathroomTiles.setText("كمية بلاط الحمامات مع الهدر الأساسي: " + formatInteger(bathroomTileQuantity) + " بلاطة");
        nicheTiles.setText("كمية بلاط النيش الإضافية: " + formatInteger(nicheTileQuantity) + " بلاطة");
        totalTiles.setText("إجمالي العدد المطلوب: " + formatInteger(totalTileQuantity) + " بلاطة");
        baseWaste.setText("نسبة هدر الشقة والحمامات الأساسية: " + formatNumber(waste) + "%");
        nicheWaste.setText("نسبة هدر النيش الإضافية: " + formatNumber(nicheWastePercent) + "%");
        totalBathroomWaste.setText("إجمالي هدر الحمامات: " + formatNumber(bathroomWastePercent) + "%");
        totalBoxes.setText("إجمالي عدد العلب: " + formatInteger(boxQuantity));
        totalCost.setText("التكلفة التقديرية للمواد: " + formatCurrency(estimatedCost));
    }

    private long ceilPositive(double value) {
        if (value <= 0) return 0;
        return (long) Math.ceil(value);
    }

    private void clearResults() {
        apartmentTiles.setText("كمية بلاط الشقة مع الهدر: 0 بلاطة");
        bathroomTiles.setText("كمية بلاط الحمامات مع الهدر الأساسي: 0 بلاطة");
        nicheTiles.setText("كمية بلاط النيش الإضافية: 0 بلاطة");
        totalTiles.setText("إجمالي العدد المطلوب: 0 بلاطة");
        baseWaste.setText("نسبة هدر الشقة والحمامات الأساسية: 0%");
        nicheWaste.setText("نسبة هدر النيش الإضافية: 0%");
        totalBathroomWaste.setText("إجمالي هدر الحمامات: 0%");
        totalBoxes.setText("إجمالي عدد العلب: 0");
        totalCost.setText("التكلفة التقديرية للمواد: 0.00");
    }

    private void resetValues() {
        loadingSavedValues = true;
        apartmentArea.setText("");
        bathroomArea.setText("");
        nicheCount.setText("0");
        tileSizeSpinner.setSelection(0);
        wastePercent.setText(formatNumber(defaultWaste[0]));
        tilesPerBox.setText("");
        pricePerSquareMeter.setText("");
        loadingSavedValues = false;
        clearResults();
        saveValues();
    }

    private void loadSavedValues() {
        loadingSavedValues = true;
        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        apartmentArea.setText(prefs.getString("apartment", ""));
        bathroomArea.setText(prefs.getString("bathroom", ""));
        nicheCount.setText(prefs.getString("niches", "0"));
        wastePercent.setText(prefs.getString("waste", formatNumber(defaultWaste[0])));
        tilesPerBox.setText(prefs.getString("perBox", ""));
        pricePerSquareMeter.setText(prefs.getString("price", ""));
        tileSizeSpinner.setSelection(prefs.getInt("tileIndex", 0));
        loadingSavedValues = false;
    }

    private void saveValues() {
        if (loadingSavedValues) return;
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("apartment", apartmentArea.getText().toString())
                .putString("bathroom", bathroomArea.getText().toString())
                .putString("niches", nicheCount.getText().toString())
                .putString("waste", wastePercent.getText().toString())
                .putString("perBox", tilesPerBox.getText().toString())
                .putString("price", pricePerSquareMeter.getText().toString())
                .putInt("tileIndex", tileSizeSpinner.getSelectedItemPosition())
                .apply();
    }

    private double parseDouble(EditText field) {
        try {
            String value = field.getText().toString().trim();
            return value.isEmpty() ? 0 : Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private int parseInt(EditText field) {
        try {
            String value = field.getText().toString().trim();
            return value.isEmpty() ? 0 : Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private String formatInteger(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    private String formatNumber(double value) {
        return String.format(Locale.US, value == Math.rint(value) ? "%.0f" : "%.1f", value);
    }

    private String formatCurrency(double value) {
        return String.format(Locale.US, "%,.2f", value);
    }

    private void printResults() {
        PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        if (printManager == null) return;
        String jobName = "Al Joud Tile Calculation";
        printManager.print(jobName, new PrintDocumentAdapter() {
            @Override
            public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                                 CancellationSignal cancellationSignal,
                                 LayoutResultCallback callback, Bundle extras) {
                if (cancellationSignal.isCanceled()) {
                    callback.onLayoutCancelled();
                    return;
                }
                PrintDocumentInfo info = new PrintDocumentInfo.Builder("aljoud-tiles")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build();
                callback.onLayoutFinished(info, true);
            }

            @Override
            public void onWrite(android.print.PageRange[] pages,
                                ParcelFileDescriptor destination,
                                CancellationSignal cancellationSignal,
                                WriteResultCallback callback) {
                String html = "<html><head><style>"
                        + "body{direction:rtl;font-family:sans-serif;padding:24px}"
                        + "h1{color:#1565C0;text-align:center}"
                        + ".row{background:#EDF5FF;border-radius:8px;padding:10px;margin:7px 0}"
                        + "</style></head><body>"
                        + "<h1>بلاط الجود – المهندسة آلاء</h1>"
                        + "<h2>حاسبة البلاط الاحترافية</h2>"
                        + "<div class=\"row\">" + apartmentTiles.getText() + "</div>"
                        + "<div class=\"row\">" + bathroomTiles.getText() + "</div>"
                        + "<div class=\"row\">" + nicheTiles.getText() + "</div>"
                        + "<div class=\"row\">" + totalTiles.getText() + "</div>"
                        + "<div class=\"row\">" + baseWaste.getText() + "</div>"
                        + "<div class=\"row\">" + nicheWaste.getText() + "</div>"
                        + "<div class=\"row\">" + totalBathroomWaste.getText() + "</div>"
                        + "<div class=\"row\">" + totalBoxes.getText() + "</div>"
                        + "<div class=\"row\">" + totalCost.getText() + "</div>"
                        + "</body></html>";
                InputStream stream = new ByteArrayInputStream(html.getBytes());
                try (FileOutputStream output = new FileOutputStream(destination.getFileDescriptor())) {
                    byte[] buffer = new byte[4096];
                    int bytesRead;
                    while ((bytesRead = stream.read(buffer)) > 0) output.write(buffer, 0, bytesRead);
                    callback.onWriteFinished(new android.print.PageRange[]{android.print.PageRange.ALL_PAGES});
                } catch (IOException e) {
                    callback.onWriteFailed(e.getMessage());
                }
            }
        }, new PrintAttributes.Builder().build());
    }
}
