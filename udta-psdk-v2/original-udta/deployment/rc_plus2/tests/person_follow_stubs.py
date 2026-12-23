"""Generate deterministic SDK/Android doubles for JVM-only follow regressions."""
import sys
from pathlib import Path
root = Path(sys.argv[1])
sources = {
"dji.sdk.keyvalue.value.common.Velocity3D": """public final class Velocity3D {
    private final Double x, y, z;
    public Velocity3D(Double x, Double y, Double z) { this.x = x; this.y = y; this.z = z; }
    public Double getX() { return x; }
    public Double getY() { return y; }
    public Double getZ() { return z; }
}""",
"android.os.SystemClock": """public final class SystemClock {
    public static long now;
    public static long elapsedRealtime() { return now; }
}""",
"android.os.Handler": """public final class Handler {
    private record Task(long at, long order, Runnable action) {}
    private final java.util.PriorityQueue<Task> queue = new java.util.PriorityQueue<>(
        java.util.Comparator.comparingLong(Task::at).thenComparingLong(Task::order));
    private long order;
    public boolean post(Runnable action) { return postDelayed(action, 0); }
    public boolean postDelayed(Runnable action, long delay) {
        queue.add(new Task(SystemClock.now + delay, order++, action)); return true;
    }
    public void removeCallbacks(Runnable action) { queue.removeIf(t -> t.action() == action); }
    public void advance(long to) {
        while (!queue.isEmpty() && queue.peek().at() <= to) {
            Task task = queue.remove();
            SystemClock.now = task.at();
            task.action().run();
        }
        SystemClock.now = to;
    }
}""",
"android.util.Log": """public final class Log {
    public static int i(String tag, String value) { return 0; }
    public static int w(String tag, String value) { return 0; }
}""",
"dji.v5.manager.aircraft.virtualstick.VirtualStickState": """public final class VirtualStickState {
    private final boolean enabled;
    public VirtualStickState(boolean enabled) { this.enabled = enabled; }
    public boolean isVirtualStickEnable() { return enabled; }
    public boolean isVirtualStickAdvancedModeEnabled() { return enabled; }
    public dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthority getCurrentFlightControlAuthorityOwner() {
        return enabled ? dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthority.MSDK
                       : dji.sdk.keyvalue.value.flightcontroller.FlightControlAuthority.RC;
    }
}""",
"dji.v5.manager.interfaces.IVirtualStickManager": """public interface IVirtualStickManager {
    void enableVirtualStick(dji.v5.common.callback.CommonCallbacks.CompletionCallback callback);
    void disableVirtualStick(dji.v5.common.callback.CommonCallbacks.CompletionCallback callback);
    void setVirtualStickAdvancedModeEnabled(boolean enabled);
    void setVirtualStickStateListener(dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener listener);
    void removeVirtualStickStateListener(dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener listener);
    void sendVirtualStickAdvancedParam(dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam command);
}""",
"dji.sdk.keyvalue.value.common.Attitude": """public final class Attitude {
    private final Double pitch, roll, yaw;
    public Attitude(Double pitch, Double roll, Double yaw) {
        this.pitch = pitch; this.roll = roll; this.yaw = yaw;
    }
    public Double getPitch() { return pitch; }
    public Double getRoll() { return roll; }
    public Double getYaw() { return yaw; }
}""",
"dji.sdk.keyvalue.value.common.LocationCoordinate2D": """public final class LocationCoordinate2D {
    private final Double lat, lon;
    public LocationCoordinate2D(Double lat, Double lon) { this.lat = lat; this.lon = lon; }
    public Double getLatitude() { return lat; }
    public Double getLongitude() { return lon; }
}""",
"dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam": """public final class VirtualStickFlightControlParam {
    public double north, east, up, yaw;
    public void setRollPitchCoordinateSystem(FlightCoordinateSystem system) {}
    public void setRollPitchControlMode(RollPitchControlMode mode) {}
    public void setVerticalControlMode(VerticalControlMode mode) {}
    public void setYawControlMode(YawControlMode mode) {}
    public void setRoll(Double value) { north = value; }
    public void setPitch(Double value) { east = value; }
    public void setVerticalThrottle(Double value) { up = value; }
    public void setYaw(Double value) { yaw = value; }
}""",
"dji.v5.manager.aircraft.virtualstick.VirtualStickManager": """public final class VirtualStickManager
        implements dji.v5.manager.interfaces.IVirtualStickManager {
    public static VirtualStickManager instance;
    public static VirtualStickManager getInstance() { return instance; }
    public android.os.Handler handler;
    public VirtualStickStateListener listener;
    public long acceptDelay = 65, releaseAt = -1;
    public int enableRequests, releases, holdCommands, scanCommands, movementCommands;
    public double lastSpeed, lastYaw, lastNorth;
    public void enableVirtualStick(dji.v5.common.callback.CommonCallbacks.CompletionCallback callback) {
        enableRequests++;
        if (acceptDelay >= 0) handler.postDelayed(callback::onSuccess, acceptDelay);
    }
    public void disableVirtualStick(dji.v5.common.callback.CommonCallbacks.CompletionCallback callback) {
        releases++;
        releaseAt = android.os.SystemClock.now;
        handler.post(callback::onSuccess);
    }
    public void setVirtualStickAdvancedModeEnabled(boolean enabled) {
        if (listener != null) listener.onVirtualStickStateUpdate(new VirtualStickState(enabled));
    }
    public void setVirtualStickStateListener(VirtualStickStateListener observer) { listener = observer; }
    public void removeVirtualStickStateListener(VirtualStickStateListener observer) { if (listener == observer) listener = null; }
    public void sendVirtualStickAdvancedParam(dji.sdk.keyvalue.value.flightcontroller.VirtualStickFlightControlParam command) {
        lastSpeed = Math.hypot(command.north, command.east);
        lastNorth = command.north;
        lastYaw = command.yaw;
        if (lastSpeed > .00001) movementCommands++;
        else if (command.yaw != 0.) scanCommands++;
        else holdCommands++;
    }
}""",
}
for enum, values in {
    "FlightControlAuthority": "RC, MSDK, UNKNOWN",
    "FlightCoordinateSystem": "GROUND",
    "RollPitchControlMode": "VELOCITY",
    "VerticalControlMode": "VELOCITY",
    "YawControlMode": "ANGULAR_VELOCITY",
    "RemoteControllerFlightMode": "P, UNKNOWN",
}.items():
    sources["dji.sdk.keyvalue.value.flightcontroller." + enum] = "public enum " + enum + " { " + values + " }"
for name, source in sources.items():
    package, simple = name.rsplit('.', 1)
    path = root.joinpath(*package.split('.'), simple + '.java')
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('package ' + package + ';\n' + source + '\n')
