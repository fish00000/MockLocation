package com.example.mocklocation;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final String AMAP_KEY = "55e6a0a2774de22286642d63b675e835";
    private DragImageView ivMap;

    private EditText etLatitude;
    private EditText etLongitude;
    private EditText etAccuracy;
    private TextView tvLocationName;
    private Switch switchWandering;
    private Button btnStart;
    private Button btnStop;
    private Button btnZoomIn;
    private Button btnZoomOut;
    private TextView tvStatus;

    private double selectedLatitude = 39.9042;
    private double selectedLongitude = 116.4074;
    private float selectedAccuracy = 10f;

    private boolean isServiceRunning = false;
    private final List<String> requiredPermissions = new ArrayList<>();

    private ExecutorService imageExecutor = Executors.newSingleThreadExecutor();
    private ExecutorService geocodeExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile int mapRequestId = 0;
    private volatile int reverseGeocodeRequestId = 0;

    private boolean isUpdatingText = false;
    private float touchStartX, touchStartY;
    private float dragOffsetX, dragOffsetY;
    private boolean isDragging = false;
    private boolean isPinching = false;
    private int currentZoom = 15;
    private float pinchStartDist = 0;
    private int pinchStartZoom = 18;

    private static String readStream(InputStream is) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(is, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line);
        }
        reader.close();
        return sb.toString();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupListeners();
        checkAndRequestPermissions();
        loadLastLocation();
        updateUIState();
        loadMapTiles();
    }

    private void initViews() {
        ivMap = findViewById(R.id.iv_map);
        etLatitude = findViewById(R.id.et_latitude);
        etLongitude = findViewById(R.id.et_longitude);
        etAccuracy = findViewById(R.id.et_accuracy);
        tvLocationName = findViewById(R.id.tv_location_name);
        switchWandering = findViewById(R.id.switch_wandering);
        btnStart = findViewById(R.id.btn_start);
        btnStop = findViewById(R.id.btn_stop);
        btnZoomIn = findViewById(R.id.btn_zoom_in);
        btnZoomOut = findViewById(R.id.btn_zoom_out);
        tvStatus = findViewById(R.id.tv_status);

        etLatitude.setText(String.format(Locale.US, "%.6f", selectedLatitude));
        etLongitude.setText(String.format(Locale.US, "%.6f", selectedLongitude));
        etAccuracy.setText(String.valueOf((int) selectedAccuracy));
    }

    private void setupListeners() {
        ivMap.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touchStartX = event.getX();
                    touchStartY = event.getY();
                    isDragging = false;
                    isPinching = false;
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (event.getPointerCount() == 2) {
                        float dx = event.getX(0) - event.getX(1);
                        float dy = event.getY(0) - event.getY(1);
                        pinchStartDist = (float) Math.sqrt(dx * dx + dy * dy);
                        pinchStartZoom = currentZoom;
                        isDragging = false;
                        isPinching = true;
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (event.getPointerCount() == 2) {
                        float dx = event.getX(0) - event.getX(1);
                        float dy = event.getY(0) - event.getY(1);
                        float dist = (float) Math.sqrt(dx * dx + dy * dy);
                        float ratio = dist / pinchStartDist;
                        int newZoom = currentZoom;
                        if (ratio > 1.3f) {
                            newZoom = Math.min(19, pinchStartZoom + 1);
                        } else if (ratio < 0.7f) {
                            newZoom = Math.max(10, pinchStartZoom - 1);
                        }
                        if (newZoom != currentZoom) {
                            currentZoom = newZoom;
                            loadMapTiles();
                        }
                    } else if (!isPinching) {
                        float dx = event.getX() - touchStartX;
                        float dy = event.getY() - touchStartY;
                        if (!isDragging && (Math.abs(dx) > 20 || Math.abs(dy) > 20)) {
                            isDragging = true;
                        }
                        if (isDragging) {
                            dragOffsetX = dx;
                            dragOffsetY = dy;
                            ivMap.setDragOffset(dx, dy);
                            ivMap.invalidate();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (isPinching) {
                        isPinching = false;
                        isDragging = false;
                    } else if (isDragging) {
                        float dx = dragOffsetX;
                        float dy = dragOffsetY;
                        dragOffsetX = 0;
                        dragOffsetY = 0;
                        ivMap.setDragOffset(0, 0);
                        ivMap.invalidate();
                        android.graphics.Matrix invertMatrix = new android.graphics.Matrix();
                        ivMap.getImageMatrix().invert(invertMatrix);
                        float[] startPts = new float[]{touchStartX, touchStartY};
                        float[] endPts = new float[]{touchStartX + dx, touchStartY + dy};
                        invertMatrix.mapPoints(startPts);
                        invertMatrix.mapPoints(endPts);
                        double deltaBitmapX = endPts[0] - startPts[0];
                        double deltaBitmapY = endPts[1] - startPts[1];
                        double n = Math.pow(2, currentZoom);
                        selectedLongitude -= deltaBitmapX * 360.0 / (n * 256);
                        double oldLatRad = selectedLatitude * Math.PI / 180;
                        double oldFracTileY = (1 - Math.log(Math.tan(oldLatRad) + 1 / Math.cos(oldLatRad)) / Math.PI) / 2.0 * n;
                        double newFracTileY = oldFracTileY - deltaBitmapY / 256.0;
                        selectedLatitude = Math.toDegrees(Math.atan(Math.sinh(Math.PI - 2 * Math.PI * newFracTileY / n)));
                        updateCoordinates();
                        loadMapTiles();
                    } else {
                        float tapX = event.getX();
                        float tapY = event.getY();
                        android.graphics.Matrix invertMatrix = new android.graphics.Matrix();
                        ivMap.getImageMatrix().invert(invertMatrix);
                        float[] pts = new float[]{tapX, tapY};
                        invertMatrix.mapPoints(pts);
                        double bitmapX = pts[0];
                        double bitmapY = pts[1];
                        int gridRadius = currentZoom >= 17 ? 1 : currentZoom >= 14 ? 2 : 3;
                        int tileSize = 256;
                        double n = Math.pow(2, currentZoom);
                        double fracTileX = (selectedLongitude + 180) / 360.0 * n;
                        double fracTileY = (1 - Math.log(Math.tan(selectedLatitude * Math.PI / 180) + 1 / Math.cos(selectedLatitude * Math.PI / 180)) / Math.PI) / 2.0 * n;
                        int centerTileX = (int) Math.floor(fracTileX);
                        int centerTileY = (int) Math.floor(fracTileY);
                        double newFracTileX = (centerTileX - gridRadius) + bitmapX / tileSize;
                        double newFracTileYTap = (centerTileY - gridRadius) + bitmapY / tileSize;
                        selectedLongitude = newFracTileX / n * 360 - 180;
                        selectedLatitude = Math.toDegrees(Math.atan(Math.sinh(Math.PI - 2 * Math.PI * newFracTileYTap / n)));
                        updateCoordinates();
                        loadMapTiles();
                        return true;
                    }
                    return true;
            }
            return false;
        });

        btnZoomIn.setOnClickListener(v -> {
            if (currentZoom < 19) {
                currentZoom++;
                loadMapTiles();
            }
        });

        btnZoomOut.setOnClickListener(v -> {
            if (currentZoom > 10) {
                currentZoom--;
                loadMapTiles();
            }
        });

        TextWatcher coordinateWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (isUpdatingText) return;
                try {
                    double lat = Double.parseDouble(etLatitude.getText().toString());
                    double lng = Double.parseDouble(etLongitude.getText().toString());
                    if (lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180) {
                        selectedLatitude = lat;
                        selectedLongitude = lng;
                        isUpdatingText = true;
                        isUpdatingText = false;
                        loadMapTiles();
                        reverseGeocode(lat, lng);
                    }
                } catch (NumberFormatException ignored) {}
            }
        };

        etLatitude.addTextChangedListener(coordinateWatcher);
        etLongitude.addTextChangedListener(coordinateWatcher);

        etAccuracy.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (isUpdatingText) return;
                try {
                    selectedAccuracy = Float.parseFloat(s.toString());
                    saveLastLocation();
                } catch (NumberFormatException ignored) {}
            }
        });

        btnStart.setOnClickListener(v -> startMockLocation());
        btnStop.setOnClickListener(v -> stopMockLocation());
    }

    private void updateCoordinates() {
        isUpdatingText = true;
        etLatitude.setText(String.format(Locale.US, "%.6f", selectedLatitude));
        etLongitude.setText(String.format(Locale.US, "%.6f", selectedLongitude));
        isUpdatingText = false;
        reverseGeocode(selectedLatitude, selectedLongitude);
        saveLastLocation();
    }

    private void saveLastLocation() {
        getSharedPreferences("mock_location", MODE_PRIVATE).edit()
                .putString("lat", String.valueOf(selectedLatitude))
                .putString("lng", String.valueOf(selectedLongitude))
                .putString("accuracy", String.valueOf(selectedAccuracy))
                .apply();
    }

    private void loadLastLocation() {
        android.content.SharedPreferences prefs = getSharedPreferences("mock_location", MODE_PRIVATE);
        String lat = prefs.getString("lat", null);
        String lng = prefs.getString("lng", null);
        String accuracy = prefs.getString("accuracy", null);
        if (lat != null && lng != null) {
            try {
                selectedLatitude = Double.parseDouble(lat);
                selectedLongitude = Double.parseDouble(lng);
                etLatitude.setText(lat);
                etLongitude.setText(lng);
                if (accuracy != null) {
                    selectedAccuracy = Float.parseFloat(accuracy);
                    etAccuracy.setText(accuracy);
                }
            } catch (NumberFormatException e) {
                // ignore, keep defaults
            }
        }
    }

    private static double[] latLngToTile(double lat, double lng, int z) {
        int n = (int) Math.pow(2, z);
        int x = (int) Math.floor((lng + 180) / 360 * n);
        int y = (int) Math.floor((1 - Math.log(Math.tan(lat * Math.PI / 180) + 1 / Math.cos(lat * Math.PI / 180)) / Math.PI) / 2 * n);
        return new double[]{x, y};
    }

    private void loadMapTiles() {
        mapRequestId++;
        final int requestId = mapRequestId;
        final double lat = selectedLatitude;
        final double lng = selectedLongitude;
        final int zoom = currentZoom;
        Log.d(TAG, "loadMapTiles: zoom=" + zoom + " lat=" + lat + " lng=" + lng + " reqId=" + requestId);

        imageExecutor.execute(() -> {
            try {
                double[] tile = latLngToTile(lat, lng, zoom);
                int tileX = (int) tile[0];
                int tileY = (int) tile[1];
                int tileSize = 256;
                int gridRadius;
                if (zoom >= 17) {
                    gridRadius = 1;
                } else if (zoom >= 14) {
                    gridRadius = 2;
                } else {
                    gridRadius = 3;
                }
                int gridSize = (gridRadius * 2 + 1) * tileSize;

                Bitmap result = Bitmap.createBitmap(gridSize, gridSize, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(result);
                canvas.drawColor(Color.parseColor("#E8E8E8"));

                ExecutorService tilePool = Executors.newFixedThreadPool(4);
                java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch((gridRadius * 2 + 1) * (gridRadius * 2 + 1));
                final Bitmap[][] tileBitmaps = new Bitmap[gridRadius * 2 + 1][gridRadius * 2 + 1];

                for (int dy = -gridRadius; dy <= gridRadius; dy++) {
                    for (int dx = -gridRadius; dx <= gridRadius; dx++) {
                        final int fdx = dx, fdy = dy;
                        tilePool.execute(() -> {
                            try {
                                if (requestId != mapRequestId) return;
                                int tx = tileX + fdx;
                                int ty = tileY + fdy;
                                int subdomain = (Math.abs(tx + ty) % 4) + 1;
                        String tileStyle = zoom <= 18 ? "8" : "7";
                        String url = "https://wprd0" + subdomain +
                                ".is.autonavi.com/appmaptile?x=" + tx +
                                "&y=" + ty + "&z=" + zoom +
                                "&lang=zh_cn&size=1&scl=1&style=" + tileStyle;
                                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                                conn.setConnectTimeout(5000);
                                conn.setReadTimeout(5000);
                                int code = conn.getResponseCode();
                                if (code == 200) {
                                    InputStream is = conn.getInputStream();
                                    tileBitmaps[fdy + gridRadius][fdx + gridRadius] = BitmapFactory.decodeStream(is);
                                    is.close();
                                }
                                conn.disconnect();
                            } catch (Exception e) {
                                Log.w(TAG, "Failed to load tile: " + e.getMessage());
                            } finally {
                                latch.countDown();
                            }
                        });
                    }
                }
                latch.await();
                tilePool.shutdownNow();

                if (requestId != mapRequestId) return;

                for (int dy = -gridRadius; dy <= gridRadius; dy++) {
                    for (int dx = -gridRadius; dx <= gridRadius; dx++) {
                        Bitmap tb = tileBitmaps[dy + gridRadius][dx + gridRadius];
                        if (tb != null) {
                            canvas.drawBitmap(tb, (dx + gridRadius) * tileSize, (dy + gridRadius) * tileSize, null);
                            tb.recycle();
                        }
                    }
                }

                mainHandler.post(() -> {
                    if (requestId == mapRequestId) {
                        Log.d(TAG, "loadMapTiles: setting bitmap zoom=" + zoom + " reqId=" + requestId);
                        ivMap.setImageBitmap(result);
                    } else {
                        Log.d(TAG, "loadMapTiles: discarding stale bitmap zoom=" + zoom + " reqId=" + requestId + " current=" + mapRequestId);
                        result.recycle();
                    }
                });

            } catch (Exception e) {
                Log.e(TAG, "Failed to load map tiles", e);
            }
        });
    }

    private void startMockLocation() {
        if (!isMockLocationEnabled()) {
            showEnableMockLocationDialog();
            return;
        }
        if (!hasPermissions()) {
            checkAndRequestPermissions();
            return;
        }

        Intent serviceIntent = new Intent(this, MockLocationService.class);
        serviceIntent.setAction(MockLocationService.ACTION_UPDATE_LOCATION);
        serviceIntent.putExtra(MockLocationService.EXTRA_LATITUDE, selectedLatitude);
        serviceIntent.putExtra(MockLocationService.EXTRA_LONGITUDE, selectedLongitude);
        serviceIntent.putExtra(MockLocationService.EXTRA_ACCURACY, selectedAccuracy);
        serviceIntent.putExtra(MockLocationService.EXTRA_WANDERING, switchWandering.isChecked());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }

        isServiceRunning = true;
        updateUIState();
        Toast.makeText(this, "模拟定位已启动", Toast.LENGTH_SHORT).show();
    }

    private void stopMockLocation() {
        Intent serviceIntent = new Intent(this, MockLocationService.class);
        serviceIntent.setAction(MockLocationService.ACTION_STOP);
        startService(serviceIntent);
        isServiceRunning = false;
        updateUIState();
        Toast.makeText(this, "模拟定位已停止", Toast.LENGTH_SHORT).show();
    }

    private boolean isMockLocationEnabled() {
        return Settings.Secure.getInt(getContentResolver(),
                Settings.Secure.ALLOW_MOCK_LOCATION, 0) != 0 || isDeveloperModeEnabled();
    }

    private boolean isDeveloperModeEnabled() {
        return Settings.Global.getInt(getContentResolver(),
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
    }

    private void showEnableMockLocationDialog() {
        new AlertDialog.Builder(this)
                .setTitle("需要开启模拟位置")
                .setMessage("请在开发者选项中开启「允许模拟位置」")
                .setPositiveButton("去设置", (d, w) ->
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)))
                .setNegativeButton("取消", null)
                .show();
    }

    private void updateUIState() {
        if (isServiceRunning) {
            btnStart.setEnabled(false);
            btnStart.setAlpha(0.5f);
            btnStop.setEnabled(true);
            btnStop.setAlpha(1f);
            tvStatus.setText("状态: 模拟定位运行中");
            tvStatus.setTextColor(Color.parseColor("#4CAF50"));
        } else {
            btnStart.setEnabled(true);
            btnStart.setAlpha(1f);
            btnStop.setEnabled(false);
            btnStop.setAlpha(0.5f);
            tvStatus.setText("状态: 未运行");
            tvStatus.setTextColor(Color.parseColor("#757575"));
        }
    }

    private boolean hasPermissions() {
        requiredPermissions.clear();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requiredPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
            requiredPermissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            requiredPermissions.add(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            requiredPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
            requiredPermissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        for (String perm : requiredPermissions) {
            if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void checkAndRequestPermissions() {
        List<String> list = new ArrayList<>();
        for (String perm : requiredPermissions) {
            if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                list.add(perm);
            }
        }
        if (!list.isEmpty()) {
            ActivityCompat.requestPermissions(this, list.toArray(new String[0]), 100);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100) {
            for (int r : grantResults) {
                if (r != PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this, "需要定位权限", Toast.LENGTH_LONG).show();
                    break;
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateUIState();
    }

    private Runnable reverseGeocodeRunnable;

    private void reverseGeocode(double lat, double lng) {
        if (reverseGeocodeRunnable != null) {
            mainHandler.removeCallbacks(reverseGeocodeRunnable);
        }
        final int reqId = ++reverseGeocodeRequestId;
        Log.d(TAG, "reverseGeocode: scheduling for lat=" + lat + " lng=" + lng + " reqId=" + reqId);
        reverseGeocodeRunnable = () -> {
            geocodeExecutor.execute(() -> {
                try {
                    String urlStr = "https://photon.komoot.io/reverse?lat="
                            + String.format(Locale.US, "%.6f", lat)
                            + "&lon=" + String.format(Locale.US, "%.6f", lng);
                    HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    conn.setRequestProperty("User-Agent", "MockLocationApp/1.0");
                    int code = conn.getResponseCode();
                    Log.d(TAG, "reverseGeocode: HTTP " + code + " reqId=" + reqId);
                    if (code == 200) {
                        String json = readStream(conn.getInputStream());
                        JSONObject obj = new JSONObject(json);
                        JSONArray features = obj.optJSONArray("features");
                        String displayName = "";
                        String shortName = "";
                        if (features != null && features.length() > 0) {
                            JSONObject props = features.getJSONObject(0).optJSONObject("properties");
                            if (props != null) {
                                String name = props.optString("name", "");
                                String street = props.optString("street", "");
                                String city = props.optString("city", "");
                                String district = props.optString("district", "");
                                StringBuilder sb = new StringBuilder();
                                if (!name.isEmpty()) sb.append(name);
                                if (!street.isEmpty()) { if (sb.length() > 0) sb.append(", "); sb.append(street); }
                                if (!district.isEmpty()) { if (sb.length() > 0) sb.append(", "); sb.append(district); }
                                if (!city.isEmpty()) { if (sb.length() > 0) sb.append(", "); sb.append(city); }
                                displayName = sb.toString();
                                shortName = name.isEmpty() ? street : name;
                            }
                        }
                        if (shortName.isEmpty()) {
                            shortName = displayName.length() > 30 ? displayName.substring(0, 30) + "..." : displayName;
                        }
                        final String finalShortName = shortName;
                        final String finalDisplayName = displayName;
                        Log.d(TAG, "reverseGeocode: result shortName=" + shortName + " displayName=" + displayName + " reqId=" + reqId);
                        mainHandler.post(() -> {
                            if (!finalShortName.isEmpty()) {
                                tvLocationName.setText(finalShortName + " | " + finalDisplayName);
                                tvLocationName.setVisibility(View.VISIBLE);
                            } else {
                                tvLocationName.setVisibility(View.GONE);
                            }
                        });
                    }
                    conn.disconnect();
                } catch (Exception e) {
                    Log.w(TAG, "Reverse geocode failed: " + e.getMessage());
                }
            });
        };
        mainHandler.postDelayed(reverseGeocodeRunnable, 300);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        imageExecutor.shutdownNow();
    }
}
