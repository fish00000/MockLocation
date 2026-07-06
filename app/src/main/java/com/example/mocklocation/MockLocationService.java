package com.example.mocklocation;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.app.NotificationCompat;

public class MockLocationService extends Service {

    private static final String TAG = "MockLocationService";
    private static final String CHANNEL_ID = "mock_location_channel";
    private static final int NOTIFICATION_ID = 1001;

    private static final String MOCK_PROVIDER_NAME = "com.example.mocklocation.provider";
    private static final long LOCATION_UPDATE_INTERVAL = 3000L;

    private LocationManager locationManager;
    private final java.util.List<String> activeProviders = new java.util.ArrayList<>();
    private Handler handler;
    private HandlerThread handlerThread;
    private Runnable locationUpdateRunnable;

    private double targetLatitude = 39.9042;
    private double targetLongitude = 116.4074;
    private float targetAccuracy = 10f;
    private float targetAltitude = 50f;
    private float targetBearing = 0f;
    private float targetSpeed = 0f;

    private boolean isRunning = false;
    private boolean isWanderingEnabled = false;
    private float wanderRadius = 0.0002f;

    public static final String ACTION_START = "com.example.mocklocation.START";
    public static final String ACTION_STOP = "com.example.mocklocation.STOP";
    public static final String ACTION_UPDATE_LOCATION = "com.example.mocklocation.UPDATE_LOCATION";
    public static final String EXTRA_LATITUDE = "extra_latitude";
    public static final String EXTRA_LONGITUDE = "extra_longitude";
    public static final String EXTRA_ACCURACY = "extra_accuracy";
    public static final String EXTRA_WANDERING = "extra_wandering";

    public interface LocationUpdateCallback {
        void onLocationUpdated(double lat, double lng);
    }

    private static LocationUpdateCallback callback;

    public static void setCallback(LocationUpdateCallback cb) {
        callback = cb;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        handlerThread = new HandlerThread("MockLocationThread");
        handlerThread.start();
        handler = new Handler(handlerThread.getLooper());
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_STOP.equals(action)) {
                stopMockLocation();
                stopForeground(true);
                stopSelf();
                return START_NOT_STICKY;
            }
            if (ACTION_UPDATE_LOCATION.equals(action)) {
                targetLatitude = intent.getDoubleExtra(EXTRA_LATITUDE, targetLatitude);
                targetLongitude = intent.getDoubleExtra(EXTRA_LONGITUDE, targetLongitude);
                targetAccuracy = intent.getFloatExtra(EXTRA_ACCURACY, targetAccuracy);
                isWanderingEnabled = intent.getBooleanExtra(EXTRA_WANDERING, isWanderingEnabled);
            }
        }

        startForeground(NOTIFICATION_ID, buildNotification());
        startMockLocation();
        return START_STICKY;
    }

    private static final String[] PROVIDER_NAMES = {
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            "fused",
            "passive",
            MOCK_PROVIDER_NAME
    };

    private void startMockLocation() {
        if (isRunning) {
            updateMockLocation();
            return;
        }

        try {
            activeProviders.clear();

            for (String providerName : PROVIDER_NAMES) {
                boolean ok = tryRegisterProvider(providerName);
                if (!ok) {
                    ok = tryRegisterProviderViaReflection(providerName);
                }
                if (ok) {
                    activeProviders.add(providerName);
                    Log.d(TAG, "Test provider registered: " + providerName);
                } else {
                    Log.w(TAG, "Failed to register provider: " + providerName);
                }
            }

            if (activeProviders.isEmpty()) {
                Log.e(TAG, "No test providers could be registered");
                return;
            }

            isRunning = true;

            locationUpdateRunnable = new Runnable() {
                @Override
                public void run() {
                    updateMockLocation();
                    handler.postDelayed(this, LOCATION_UPDATE_INTERVAL);
                }
            };
            handler.post(locationUpdateRunnable);

            Log.d(TAG, "Mock location started on providers: " + activeProviders + " coords: " + targetLatitude + ", " + targetLongitude);
        } catch (SecurityException e) {
            Log.e(TAG, "Security exception: " + e.getMessage());
        } catch (Exception e) {
            Log.e(TAG, "Error starting mock location: " + e.getMessage());
        }
    }

    private boolean tryRegisterProvider(String providerName) {
        try {
            locationManager.addTestProvider(
                    providerName,
                    false, false, false, false, false, true, true,
                    android.location.Criteria.POWER_LOW,
                    android.location.Criteria.ACCURACY_FINE
            );
            locationManager.setTestProviderEnabled(providerName, true);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean tryRegisterProviderViaReflection(String providerName) {
        try {
            java.lang.reflect.Field mProvidersField = locationManager.getClass().getDeclaredField("mProviders");
            mProvidersField.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> mProviders = (java.util.Map<String, Object>) mProvidersField.get(locationManager);

            Object mockProvider;
            try {
                Class<?> mockProviderClass = Class.forName("android.location.MockProvider");
                mockProvider = mockProviderClass.getConstructor(String.class, boolean.class, boolean.class)
                        .newInstance(providerName, false, false);
            } catch (Exception e) {
                Log.w(TAG, "Cannot create MockProvider via reflection for " + providerName + ": " + e.getMessage());
                return false;
            }

            mProviders.put(providerName, mockProvider);

            java.lang.reflect.Method setEnabledMethod = mockProvider.getClass().getMethod("setEnabled", boolean.class);
            setEnabledMethod.invoke(mockProvider, true);

            Log.d(TAG, "Registered provider via reflection: " + providerName);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Reflection failed for " + providerName + ": " + e.getMessage());
            return false;
        }
    }

    private void updateMockLocation() {
        if (!isRunning) return;

        double lat = targetLatitude;
        double lng = targetLongitude;

        if (isWanderingEnabled) {
            lat += (Math.random() - 0.5) * wanderRadius * 2;
            lng += (Math.random() - 0.5) * wanderRadius * 2;
        }

        try {
            for (String providerName : activeProviders) {
                Location mockLocation = new Location(providerName);
                mockLocation.setLatitude(lat);
                mockLocation.setLongitude(lng);
                mockLocation.setAltitude(targetAltitude);
                mockLocation.setAccuracy(targetAccuracy);
                mockLocation.setBearing(targetBearing);
                mockLocation.setSpeed(targetSpeed);
                mockLocation.setTime(System.currentTimeMillis());
                mockLocation.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
                locationManager.setTestProviderLocation(providerName, mockLocation);
            }

            if (callback != null) {
                callback.onLocationUpdated(lat, lng);
            }

            updateNotification(String.format("模拟定位中: %.6f, %.6f", lat, lng));
        } catch (Exception e) {
            Log.e(TAG, "Error updating mock location: " + e.getMessage());
        }
    }

    private void stopMockLocation() {
        isRunning = false;
        if (handler != null && locationUpdateRunnable != null) {
            handler.removeCallbacks(locationUpdateRunnable);
        }
        try {
            if (locationManager != null) {
                for (String providerName : activeProviders) {
                    try {
                        locationManager.removeTestProvider(providerName);
                    } catch (Exception e) {
                        Log.w(TAG, "Error removing provider " + providerName + ": " + e.getMessage());
                    }
                }
                activeProviders.clear();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error stopping mock location: " + e.getMessage());
        }
        Log.d(TAG, "Mock location stopped");
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "模拟定位服务",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("后台模拟定位服务通知");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        return buildNotification("模拟定位服务运行中");
    }

    private Notification buildNotification(String text) {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, notificationIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, MockLocationService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("虚拟定位")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentIntent(pendingIntent)
                .addAction(android.R.drawable.ic_media_pause, "停止", stopPendingIntent)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(text));
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        stopMockLocation();
        if (handlerThread != null) {
            handlerThread.quitSafely();
        }
        super.onDestroy();
    }
}
