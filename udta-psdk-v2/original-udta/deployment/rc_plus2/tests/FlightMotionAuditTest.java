package org.udta.fieldvision;

import android.os.Handler;
import android.os.SystemClock;
import dji.sdk.keyvalue.value.common.Attitude;
import dji.sdk.keyvalue.value.common.Velocity3D;
import dji.v5.manager.aircraft.virtualstick.VirtualStickManager;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import org.json.JSONObject;

/** JVM test: the JSON implementation must precede android.jar on the runtime classpath. */
public final class FlightMotionAuditTest {
    public static void main(String[] args) throws Exception {
        Handler handler = new Handler();
        VirtualStickManager.instance = new VirtualStickManager();
        MannequinFlight flight = new MannequinFlight(handler, () -> null, () -> true, () -> 0., () -> {});
        ArrayList<JSONObject> commands = new ArrayList<>();
        ArrayList<JSONObject> motions = new ArrayList<>();
        flight.setAudit((kind, value) -> { if (kind.equals("flight_command")) commands.add(value); else motions.add(value); });
        set(flight, "aircraftVelocity", new Velocity3D(.2, -.1, .05));
        set(flight, "aircraftAttitude", new Attitude(2., -1., 90.));
        set(flight, "velocityAt", 1000L);
        set(flight, "aircraftAttitudeAt", 1050L);
        SystemClock.now = 1100;
        Method send = MannequinFlight.class.getDeclaredMethod("send", double.class, double.class, double.class);
        send.setAccessible(true);
        send.invoke(flight, 1.5, .5, 0.);
        JSONObject command = commands.get(0);
        check(command.getDouble("north_mps") == 1.5 && command.getDouble("actual_north_mps") == .2,
            "requested movement cannot overwrite measured aircraft velocity");
        check(command.getDouble("actual_down_mps") == .05 && command.getDouble("aircraft_pitch_deg") == 2.,
            "preserve NED velocity and body attitude separately from gimbal");
        check(command.getLong("velocity_age_ms") == 100 && command.getLong("aircraft_attitude_age_ms") == 50,
            "each measured quantity retains its own age");
        Method record = MannequinFlight.class.getDeclaredMethod("recordMotion");
        record.setAccessible(true);
        record.invoke(flight);
        SystemClock.now = 1150;
        record.invoke(flight);
        check(motions.size() == 1, "motion audit rate bounded to 10 Hz");
        SystemClock.now = 1200;
        set(flight, "aircraftVelocity", new Velocity3D(Double.NaN, null, 0.));
        record.invoke(flight);
        check(motions.size() == 2 && motions.get(1).isNull("actual_north_mps")
            && motions.get(1).isNull("actual_east_mps"), "invalid values explicitly logged as null");
        SystemClock.now = 1300;
        set(flight, "aircraftVelocity", null);
        record.invoke(flight);
        check(motions.get(2).getLong("velocity_age_ms") == -1
            && !motions.get(2).has("actual_north_mps"), "unavailable feedback cannot look like zero velocity");
        System.out.println("FlightMotionAuditTest passed");
    }

    private static void set(Object instance, String name, Object value) throws Exception {
        Field field = MannequinFlight.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(instance, value);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
