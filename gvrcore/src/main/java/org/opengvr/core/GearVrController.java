package org.opengvr.core;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.UUID;

/**
 * Pilote de la manette Gear VR (SM-R324/R325) en Bluetooth LE, sans le logiciel Oculus/Samsung.
 *
 * Protocole (repris de Gear VR Service) :
 *  - service 4f63756c-7573-2054-6872-65656d6f7465 (« Oculus Threemote ») ;
 *  - ...d281 : données (notifications), ...d282 : commandes ;
 *  - initialisation : 0800 (mode VR) -> 0500 (réglages) -> 0300 (calibration) -> 0100 (capteurs),
 *    puis 0400 (maintien) toutes les 10 s ;
 *  - paquet de données de 60 octets : 3 échantillons IMU de 16 octets (horodatage, accéléro, gyro),
 *    magnétomètre en 48, pavé tactile en 54..56, boutons en 58.
 */
@SuppressLint("MissingPermission")
public class GearVrController {
    private static final String TAG = "GearVrController";

    public static final UUID SERVICE = UUID.fromString("4f63756c-7573-2054-6872-65656d6f7465");
    public static final UUID DATA = UUID.fromString("c8c51726-81bc-483b-a052-f7a14ea3d281");
    public static final UUID COMMAND = UUID.fromString("c8c51726-81bc-483b-a052-f7a14ea3d282");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");

    public static final int BTN_TRIGGER = 1;
    public static final int BTN_HOME = 2;
    public static final int BTN_BACK = 4;
    public static final int BTN_TOUCHPAD = 8;
    public static final int BTN_VOL_UP = 16;
    public static final int BTN_VOL_DOWN = 32;

    private static final byte[] CMD_SENSOR = {0x01, 0x00};
    private static final byte[] CMD_CALIBRATE = {0x03, 0x00};
    private static final byte[] CMD_KEEPALIVE = {0x04, 0x00};
    private static final byte[] CMD_SETTINGS = {0x05, 0x00};
    private static final byte[] CMD_VR_MODE = {0x08, 0x00};

    public enum Status { DISCONNECTED, SEARCHING, CONNECTING, INITIALIZING, CONNECTED }

    public interface Listener {
        /** Appelé depuis un thread Bluetooth à chaque paquet. */
        void onControllerState(ControllerState state);
        void onControllerStatus(Status status, String message);
    }

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ControllerState state = new ControllerState();
    private final Orientation orientation = new Orientation();
    private Listener listener;

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic commandChar;
    private Status status = Status.DISCONNECTED;
    private boolean wanted;
    private int initStep;
    private int retries;
    private boolean gotSettings, gotCalibration;
    private long lastPacketMs;
    private int packetCount;

    // File des opérations GATT (Android n'en accepte qu'une à la fois)
    private final ArrayDeque<Runnable> gattQueue = new ArrayDeque<>();
    private boolean gattBusy;

    public GearVrController(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public Status getStatus() {
        return status;
    }

    public ControllerState getState() {
        synchronized (state) {
            ControllerState c = state.copy();
            // Plus de données depuis 1,5 s (manette éteinte, hors de portée) : considérée absente
            if (c.connected && System.nanoTime() - lastDataNs > 1_500_000_000L) {
                c.connected = false;
            }
            return c;
        }
    }

    /** Heure (System.nanoTime) des dernières données reçues de la manette. */
    private volatile long lastDataNs;

    /**
     * Correction manuelle de la dérive autour de la verticale, en degrés par seconde
     * (positif : fait tourner le pointeur vers la gauche, pour compenser une dérive à droite).
     */
    public void setYawDrift(float degreesPerSecond) {
        orientation.yawDrift = (float) Math.toRadians(degreesPerSecond);
    }

    /** Durée (s) d'immobilité, manette retournée, avant calibration du gyroscope (0 = désactivée). */
    public void setCalibrationSeconds(int seconds) {
        orientation.calNs = seconds <= 0 ? 0 : Math.max(2, seconds) * 1_000_000_000L;
    }

    /** Correction automatique de la dérive quand la manette est immobile. */
    public void setAutoBias(boolean on) {
        orientation.autoBias = on;
    }

    /** Applique les réglages de la manette (dérive, calibration). */
    public void applySettings(VrSettings s) {
        setYawDrift(s.controllerDrift);
        setCalibrationSeconds(s.controllerCalibrationSeconds);
        setAutoBias(s.controllerAutoBias);
    }

    /** Remet l'orientation de la manette à « droit devant ». */
    public void recenter() {
        orientation.recenter();
    }

    /** Trouve une manette déjà appairée dans les réglages Bluetooth d'Android. */
    public static BluetoothDevice findBondedController(Context context) {
        BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null || !adapter.isEnabled()) {
            return null;
        }
        try {
            for (BluetoothDevice d : adapter.getBondedDevices()) {
                String name = d.getName();
                if (name != null && name.contains("Gear VR Controller")) {
                    return d;
                }
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Permission Bluetooth manquante", e);
        }
        return null;
    }

    public void connect() {
        // Déjà en cours ou connectée : une 2e connexion par-dessus casserait la première
        if (status == Status.CONNECTING || status == Status.INITIALIZING || status == Status.CONNECTED) {
            wanted = true;
            return;
        }
        wanted = true;
        BluetoothDevice device;
        try {
            device = findBondedController(context);
        } catch (SecurityException e) {
            setStatus(Status.DISCONNECTED, "Permission Bluetooth refusée");
            return;
        }
        if (device == null) {
            startScan();
            return;
        }
        connectDevice(device);
    }

    private void connectDevice(BluetoothDevice device) {
        String name;
        try {
            name = device.getName();
        } catch (SecurityException e) {
            name = device.getAddress();
        }
        setStatus(Status.CONNECTING, name);
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
            } else {
                gatt = device.connectGatt(context, false, callback);
            }
        } catch (SecurityException e) {
            setStatus(Status.DISCONNECTED, "Permission Bluetooth refusée");
        }
    }

    // --- Recherche d'une manette non appairée ---

    private BluetoothLeScanner scanner;
    private boolean scanning;

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice d = result.getDevice();
            String name = result.getScanRecord() != null ? result.getScanRecord().getDeviceName() : null;
            if (name == null || !name.contains("Gear VR Controller")) {
                return;
            }
            stopScan();
            handler.post(() -> {
                if (wanted && gatt == null) {
                    connectDevice(d);
                }
            });
        }

        @Override
        public void onScanFailed(int errorCode) {
            scanning = false;
            setStatus(Status.DISCONNECTED, "Recherche Bluetooth impossible (erreur " + errorCode + ")");
            handler.postDelayed(GearVrController.this::retryConnect, 5000);
        }
    };

    private int scanRound;

    private void startScan() {
        if (scanning) {
            return;
        }
        BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null || !adapter.isEnabled() || Build.VERSION.SDK_INT < 21) {
            setStatus(Status.DISCONNECTED, "Bluetooth désactivé");
            handler.postDelayed(this::retryConnect, 5000);
            return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            handler.postDelayed(this::retryConnect, 5000);
            return;
        }
        try {
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
            // Une recherche sur deux est filtrée (fabricant Samsung, service de la manette) :
            // certains téléphones (S9 en mode VR) refusent les recherches non filtrées en les
            // croyant « écran éteint ». Le nom est de toute façon vérifié dans onScanResult.
            java.util.List<android.bluetooth.le.ScanFilter> filters = null;
            if ((scanRound++ & 1) == 1) {
                filters = new java.util.ArrayList<>();
                filters.add(new android.bluetooth.le.ScanFilter.Builder()
                        .setManufacturerData(0x0075, new byte[0]).build());
                filters.add(new android.bluetooth.le.ScanFilter.Builder()
                        .setServiceUuid(new android.os.ParcelUuid(SERVICE)).build());
            }
            scanner.startScan(filters, settings, scanCallback);
            scanning = true;
            setStatus(Status.SEARCHING, "Appuyez sur Home de la manette (ou maintenez-le pour l'appairer)");
            // On relance la recherche régulièrement (Android limite les recherches longues)
            handler.postDelayed(() -> {
                if (scanning) {
                    stopScan();
                    retryConnect();
                }
            }, 20000);
        } catch (SecurityException e) {
            setStatus(Status.DISCONNECTED, "Permission de localisation/Bluetooth refusée (nécessaire pour la recherche)");
            handler.postDelayed(this::retryConnect, 5000);
        }
    }

    private void stopScan() {
        if (scanning && scanner != null) {
            try {
                scanner.stopScan(scanCallback);
            } catch (Exception ignored) {
            }
        }
        scanning = false;
    }

    private void retryConnect() {
        if (wanted && gatt == null) {
            connect();
        }
    }

    public void disconnect() {
        wanted = false;
        stopScan();
        handler.removeCallbacksAndMessages(null);
        closeGatt();
        setStatus(Status.DISCONNECTED, null);
    }

    private void closeGatt() {
        synchronized (gattQueue) {
            gattQueue.clear();
            gattBusy = false;
        }
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (SecurityException ignored) {
            }
            gatt = null;
        }
        commandChar = null;
    }

    private void setStatus(Status s, String message) {
        status = s;
        if (s != Status.CONNECTED) {
            synchronized (state) {
                state.connected = false;   // sinon le pointeur reste figé sur la dernière visée
            }
        }
        Log.i(TAG, "Statut " + s + (message != null ? " : " + message : ""));
        Listener l = listener;
        if (l != null) {
            l.onControllerStatus(s, message);
        }
    }

    // --- File GATT ---

    private void enqueue(Runnable op) {
        synchronized (gattQueue) {
            gattQueue.add(op);
        }
        nextOp();
    }

    private void nextOp() {
        Runnable op;
        synchronized (gattQueue) {
            if (gattBusy || gattQueue.isEmpty()) {
                return;
            }
            op = gattQueue.poll();
            gattBusy = true;
        }
        handler.post(op);
    }

    private void opDone() {
        synchronized (gattQueue) {
            gattBusy = false;
        }
        nextOp();
    }

    private void sendCommand(byte[] cmd) {
        enqueue(() -> {
            BluetoothGattCharacteristic c = commandChar;
            if (gatt == null || c == null) {
                opDone();
                return;
            }
            c.setValue(cmd);
            c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            boolean ok;
            try {
                ok = gatt.writeCharacteristic(c);
            } catch (SecurityException e) {
                ok = false;
            }
            if (!ok) {
                opDone();
            }
        });
    }

    // --- Séquence d'initialisation ---

    private final Runnable initRunnable = new Runnable() {
        @Override
        public void run() {
            if (gatt == null) {
                return;
            }
            // Chaque étape est renvoyée jusqu'à 10 fois tant que la manette ne répond pas.
            switch (initStep) {
                case 0:
                    sendCommand(CMD_VR_MODE);
                    break;
                case 1:
                    sendCommand(CMD_SETTINGS);
                    break;
                case 2:
                    sendCommand(CMD_CALIBRATE);
                    break;
                case 3:
                    sendCommand(CMD_SENSOR);
                    break;
                default:
                    return;
            }
            if (++retries > 10) {
                // Pas de réponse : on passe quand même à l'étape suivante.
                Log.w(TAG, "Pas de réponse à l'étape " + initStep);
                advanceInit();
                return;
            }
            handler.postDelayed(this, initStep == 3 ? 300 : 150);
        }
    };

    private void advanceInit() {
        handler.removeCallbacks(initRunnable);
        initStep++;
        retries = 0;
        if (initStep <= 3) {
            handler.post(initRunnable);
        }
    }

    private final Runnable keepAlive = new Runnable() {
        @Override
        public void run() {
            if (gatt == null) {
                return;
            }
            sendCommand(CMD_KEEPALIVE);
            if (SystemClock.elapsedRealtime() - lastPacketMs > 3000 && status == Status.CONNECTED) {
                // Le flux s'est arrêté : on relance le mode capteurs.
                sendCommand(CMD_SENSOR);
            }
            handler.postDelayed(this, 10000);
        }
    };

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int gattStatus, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                setStatus(Status.INITIALIZING, "Découverte des services");
                try {
                    if (Build.VERSION.SDK_INT >= 21) {
                        g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                    }
                    // Les paquets font 60 octets : il faut une MTU d'au moins 63.
                    if (Build.VERSION.SDK_INT >= 21 && !g.requestMtu(185)) {
                        g.discoverServices();
                    }
                } catch (SecurityException e) {
                    Log.w(TAG, e);
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                handler.post(() -> {
                    handler.removeCallbacks(initRunnable);
                    handler.removeCallbacks(keepAlive);
                    closeGatt();
                    setStatus(Status.DISCONNECTED, "Manette déconnectée (statut " + gattStatus + ")");
                    if (wanted) {
                        handler.postDelayed(GearVrController.this::retryConnect, 2000);
                    }
                });
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int st) {
            Log.i(TAG, "MTU = " + mtu);
            try {
                g.discoverServices();
            } catch (SecurityException e) {
                Log.w(TAG, e);
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int st) {
            BluetoothGattService svc = g.getService(SERVICE);
            if (svc == null) {
                setStatus(Status.INITIALIZING, "Service manette introuvable");
                return;
            }
            BluetoothGattCharacteristic data = svc.getCharacteristic(DATA);
            commandChar = svc.getCharacteristic(COMMAND);
            if (data == null || commandChar == null) {
                setStatus(Status.INITIALIZING, "Caractéristiques manette introuvables");
                return;
            }
            enqueue(() -> enableNotify(g, data));
            BluetoothGattService bat = g.getService(BATTERY_SERVICE);
            if (bat != null && bat.getCharacteristic(BATTERY_LEVEL) != null) {
                enqueue(() -> {
                    try {
                        if (!g.readCharacteristic(bat.getCharacteristic(BATTERY_LEVEL))) {
                            opDone();
                        }
                    } catch (SecurityException e) {
                        opDone();
                    }
                });
            }
            initStep = 0;
            retries = 0;
            gotSettings = gotCalibration = false;
            handler.postDelayed(initRunnable, 800);
            handler.postDelayed(keepAlive, 10000);
        }

        private void enableNotify(BluetoothGatt g, BluetoothGattCharacteristic c) {
            try {
                g.setCharacteristicNotification(c, true);
                BluetoothGattDescriptor d = c.getDescriptor(CCCD);
                if (d == null) {
                    opDone();
                    return;
                }
                d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                if (!g.writeDescriptor(d)) {
                    opDone();
                }
            } catch (SecurityException e) {
                opDone();
            }
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int st) {
            opDone();
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int st) {
            opDone();
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int st) {
            if (BATTERY_LEVEL.equals(c.getUuid()) && c.getValue() != null && c.getValue().length > 0) {
                synchronized (state) {
                    state.battery = c.getValue()[0] & 0xFF;
                }
            }
            opDone();
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (!DATA.equals(c.getUuid())) {
                return;
            }
            byte[] v = c.getValue();
            if (v == null) {
                return;
            }
            handlePacket(v);
        }
    };

    private void handlePacket(byte[] v) {
        int len = v.length;
        if (len == 2) {
            // Accusé de réception d'une commande (ex. « 08 00 »)
            if (v[0] == 0x08 && initStep == 0) {
                handler.post(this::advanceInit);
            }
            return;
        }
        if (len == 40 || len == 68) {
            gotSettings = true;
            if (initStep == 1) {
                handler.post(this::advanceInit);
            }
            return;
        }
        if (len == 66) {
            gotCalibration = true;
            if (initStep == 2) {
                handler.post(this::advanceInit);
            }
            return;
        }
        if (len < 60) {
            return;
        }

        if (initStep == 3) {
            handler.post(this::advanceInit);
            handler.post(() -> setStatus(Status.CONNECTED, "Manette prête"));
        }
        lastPacketMs = SystemClock.elapsedRealtime();
        packetCount++;

        int samples = (len - 10) / 16;
        int buttons = v[len - 2] & 0xFF;
        int touchBase = samples * 16 + 6;
        int touchFlag = (v[touchBase] & 0xF0) >> 4;
        int tx = (((v[touchBase] & 0x0F) << 6) | ((v[touchBase + 1] & 0xFC) >> 2)) & 0x3FF;
        int ty = (((v[touchBase + 1] & 0x03) << 8) | (v[touchBase + 2] & 0xFF)) & 0x3FF;

        // Échantillons IMU : on les intègre tous pour l'orientation.
        long now = SystemClock.elapsedRealtimeNanos();
        float[] acc = new float[3];
        float[] gyr = new float[3];
        for (int i = 0; i < samples; i++) {
            int b = i * 16;
            // Repère du capteur : z vers le haut quand la manette est posée à plat
            // (mesuré : accéléro ≈ (0, 0, +g)), y vers l'avant (bout de la gâchette).
            // Repère utilisé ici : x droite, y haut, -z avant  =>  (x, z, -y).
            float ax = s16(v, b + 4) * 9.80665f / 2048f;
            float ay = s16(v, b + 6) * 9.80665f / 2048f;
            float az = s16(v, b + 8) * 9.80665f / 2048f;
            float gx = s16(v, b + 10) * 0.017453292f / 14.285f;
            float gy = s16(v, b + 12) * 0.017453292f / 14.285f;
            float gz = s16(v, b + 14) * 0.017453292f / 14.285f;
            acc[0] = ax; acc[1] = az; acc[2] = -ay;
            gyr[0] = gx; gyr[1] = gz; gyr[2] = -gy;
            orientation.update(acc, gyr, now - (long) (samples - 1 - i) * 1_000_000_000L / 180, buttons);
        }

        ControllerState snapshot;
        synchronized (state) {
            lastDataNs = System.nanoTime();
            state.connected = true;
            state.buttons = buttons & 0x3F;
            state.touching = touchFlag == 1 || ((tx != 0 || ty != 0) && touchFlag != 2);
            if (state.touching) {
                state.touchX = tx;
                state.touchY = ty;
                state.touchMax = Math.max(state.touchMax, Math.max(tx, ty));
            }
            System.arraycopy(acc, 0, state.accel, 0, 3);
            System.arraycopy(gyr, 0, state.gyro, 0, 3);
            orientation.get(state.orientation);
            state.calibrations = orientation.calibrations;
            state.packets = packetCount;
            state.lastRaw = v.clone();
            snapshot = state.copy();
        }
        Listener l = listener;
        if (l != null) {
            l.onControllerState(snapshot);
        }
    }

    private static short s16(byte[] v, int off) {
        return (short) ((v[off] & 0xFF) | (v[off + 1] << 8));
    }

    /**
     * Orientation de la manette par intégration du gyroscope, avec correction lente du
     * tangage/roulis par l'accéléromètre et estimation du biais du gyro à l'arrêt.
     * Le lacet dérive lentement : le bouton Home recentre.
     */
    static class Orientation {
        // Quaternion manette -> monde (w, x, y, z), monde : y haut, -z devant
        private float qw = 1, qx, qy, qz;
        private final float[] bias = new float[3];
        private long lastNs;
        private int stillCount;
        private boolean recenterPending = true;
        volatile float yawDrift;
        // Calibration « manette retournée à plat et immobile » (comme le fait Samsung)
        private final float[] calSum = new float[3];
        private int calCount;
        private long calStartNs;
        volatile int calibrations;
        volatile long calNs = 5_000_000_000L;
        volatile boolean autoBias = true;

        synchronized void recenter() {
            recenterPending = true;
        }

        synchronized void update(float[] acc, float[] gyrRaw, long tNs, int buttons) {
            float dt = lastNs == 0 ? 0 : (tNs - lastNs) / 1e9f;
            lastNs = tNs;
            if (dt <= 0 || dt > 0.1f) {
                dt = 1f / 180f;
            }

            // Estimation du biais quand la manette est immobile (après correction du biais
            // déjà connu, pour que l'estimation converge même si le biais initial est grand)
            float cx = gyrRaw[0] - bias[0], cy = gyrRaw[1] - bias[1], cz = gyrRaw[2] - bias[2];
            float gm = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
            float am = (float) Math.sqrt(acc[0] * acc[0] + acc[1] * acc[1] + acc[2] * acc[2]);
            // Seuils stricts (moins de 2°/s pendant 1 s) : un mouvement lent de la main ne doit pas
            // être pris pour de la dérive (sinon le pointeur « glisse » tout seul)
            if (autoBias && gm < 0.035f && Math.abs(am - 9.81f) < 0.4f) {
                if (++stillCount > 180) {
                    for (int i = 0; i < 3; i++) {
                        bias[i] += (gyrRaw[i] - bias[i]) * 0.02f;
                    }
                }
            } else {
                stillCount = 0;
            }

            // Manette retournée (face vers le bas, donc gravité vers -y dans notre repère),
            // posée à plat et immobile (5 s par défaut, réglable) : moyenne du gyroscope = biais.
            boolean upsideDown = acc[1] < -9.0f && Math.abs(acc[0]) < 1.5f && Math.abs(acc[2]) < 1.5f;
            if (calNs > 0 && upsideDown && gm < 0.15f) {
                if (calCount == 0) {
                    calStartNs = tNs;
                }
                for (int i = 0; i < 3; i++) {
                    calSum[i] += gyrRaw[i];
                }
                calCount++;
                if (tNs - calStartNs > calNs && calCount > 100) {
                    for (int i = 0; i < 3; i++) {
                        bias[i] = calSum[i] / calCount;
                        calSum[i] = 0;
                    }
                    calCount = 0;
                    calibrations++;
                    Log.i(TAG, String.format(java.util.Locale.US, "Manette calibrée (retournée) : biais %.4f %.4f %.4f rad/s",
                            bias[0], bias[1], bias[2]));
                }
            } else if (calCount != 0) {
                calCount = 0;
                calSum[0] = calSum[1] = calSum[2] = 0;
            }

            float wx = gyrRaw[0] - bias[0], wy = gyrRaw[1] - bias[1], wz = gyrRaw[2] - bias[2];

            // Correction de gravité (filtre complémentaire, type Mahony)
            if (am > 0.1f && Math.abs(am - 9.81f) < 2f) {
                float ax = acc[0] / am, ay = acc[1] / am, az = acc[2] / am;
                // Direction du « haut » monde exprimée dans le repère manette
                float ux = 2 * (qx * qy + qw * qz);
                float uy = qw * qw - qx * qx + qy * qy - qz * qz;
                float uz = 2 * (qy * qz - qw * qx);
                // Erreur = mesuré x estimé
                float ex = ay * uz - az * uy;
                float ey = az * ux - ax * uz;
                float ez = ax * uy - ay * ux;
                float k = 2.0f;
                wx += k * ex;
                wy += k * ey;
                wz += k * ez;
            }

            float hx = wx * dt * 0.5f, hy = wy * dt * 0.5f, hz = wz * dt * 0.5f;
            float nw = qw - qx * hx - qy * hy - qz * hz;
            float nx = qx + qw * hx + qy * hz - qz * hy;
            float ny = qy + qw * hy - qx * hz + qz * hx;
            float nz = qz + qw * hz + qx * hy - qy * hx;
            float n = (float) Math.sqrt(nw * nw + nx * nx + ny * ny + nz * nz);
            qw = nw / n; qx = nx / n; qy = ny / n; qz = nz / n;

            // Correction manuelle de dérive : rotation autour de la verticale du monde
            if (yawDrift != 0) {
                float half = yawDrift * dt * 0.5f;
                float c = (float) Math.cos(half), s = (float) Math.sin(half);
                float nw2 = c * qw - s * qy;
                float nx2 = c * qx + s * qz;
                float ny2 = c * qy + s * qw;
                float nz2 = c * qz - s * qx;
                qw = nw2; qx = nx2; qy = ny2; qz = nz2;
            }

            if (recenterPending) {
                removeYaw();
                recenterPending = false;
            }
        }

        /** Annule le lacet courant pour que la manette pointe vers -z. */
        private void removeYaw() {
            // Direction pointée (-z manette) dans le monde
            float fx = -(2 * (qx * qz + qw * qy));
            float fz = -(1 - 2 * (qx * qx + qy * qy));
            float yaw = (float) Math.atan2(-fx, -fz);
            float c = (float) Math.cos(-yaw / 2), s = (float) Math.sin(-yaw / 2);
            // q = rotY(-yaw) * q
            float nw = c * qw - s * qy;
            float nx = c * qx + s * qz;
            float ny = c * qy + s * qw;
            float nz = c * qz - s * qx;
            qw = nw; qx = nx; qy = ny; qz = nz;
        }

        synchronized void get(float[] out) {
            out[0] = qw; out[1] = qx; out[2] = qy; out[3] = qz;
        }
    }
}
