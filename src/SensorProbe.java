import javax.microedition.sensor.SensorInfo;
import javax.microedition.sensor.SensorListener;
import javax.microedition.sensor.SensorManager;

/**
 * Przeglada czujniki JSR-256 i nasluchuje zmian ich dostepnosci.
 * Ladowana przez Class.forName - bez JSR-256 w telefonie po prostu sie nie uruchomi.
 */
final class SensorProbe implements Runnable, SensorListener {
    public void run() {
        try {
            SensorInfo[] all = SensorManager.findSensors(null, null);
            StringBuffer sb = new StringBuffer();
            for (int i = 0; all != null && i < all.length; i++) {
                SensorInfo s = all[i];
                if (sb.length() > 0) sb.append("; ");
                sb.append(name(s));
                if (!s.isAvailable()) sb.append(" (niedost\u0119pny)");
                try {
                    if (s.isAvailabilityPushSupported()) SensorManager.addSensorListener(this, s);
                } catch (Throwable t) { }
            }
            HeadsetWatch.sensors = sb.length() > 0 ? sb.toString() : "brak czujnik\u00F3w";
        } catch (Throwable t) {
            HeadsetWatch.sensors = "b\u0142\u0105d czujnik\u00F3w: " + t.toString();
        }
        HeadsetWatch.changes++;
    }

    private static String name(SensorInfo s) {
        String d = s.getDescription();
        String n = s.getQuantity() + "/" + s.getContextType();
        return d != null && d.length() > 0 && !d.equals(s.getQuantity()) ? n + " [" + d + "]" : n;
    }

    public void sensorAvailable(SensorInfo info) {
        HeadsetWatch.sensorChange(name(info), true);
    }

    public void sensorUnavailable(SensorInfo info) {
        HeadsetWatch.sensorChange(name(info), false);
    }
}
