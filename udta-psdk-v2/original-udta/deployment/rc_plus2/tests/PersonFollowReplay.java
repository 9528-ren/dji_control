package org.udta.fieldvision;

import android.os.Handler;
import android.os.SystemClock;
import dji.sdk.keyvalue.value.common.Attitude;
import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.v5.manager.aircraft.virtualstick.VirtualStickManager;
import dji.v5.manager.aircraft.virtualstick.VirtualStickState;
import dji.v5.manager.aircraft.virtualstick.VirtualStickStateListener;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class PersonFollowReplay {
    private static final long ORIGIN = 5000;
    private static final String ID = "selected-person";
    private static final LocationCoordinate2D POSITION = new LocationCoordinate2D(30., 120.);

    private static final class Fixture {
        final Handler handler = new Handler();
        final VirtualStickManager sdk = new VirtualStickManager();
        final MannequinFlight flight = new MannequinFlight(handler, () -> null, () -> true, () -> 0., () -> {});
        final long start;
        final double pitch;
        String previous = "";
        long firstActive = -1;
        Fixture(long start, double pitch, long acknowledgementDelay) throws Exception {
            SystemClock.now = ORIGIN;
            this.start = start;
            this.pitch = pitch;
            VirtualStickManager.instance = sdk;
            sdk.handler = handler;
            sdk.acceptDelay = acknowledgementDelay;
            set("monitoring", true);
            set("airborne", true);
            set("gps", true);
            set("homeSet", true);
            set("lowBattery", false);
            set("failsafe", false);
            set("height", 7.9);
            set("position", POSITION);
            set("gimbal", new Attitude(pitch, 0., 0.));
            set("authority", new VirtualStickState(false));
            java.util.Arrays.fill((Integer[]) get("sticks"), 0);
            sdk.listener = (VirtualStickStateListener) get("authorityListener");
            Runnable telemetry = new Runnable() {
                @Override public void run() {
                    try {
                        for (String name : new String[] {"altitudeAt", "locationAt", "attitudeAt"})
                            set(name, SystemClock.now);
                    } catch (Exception exception) { throw new IllegalStateException(exception); }
                    handler.postDelayed(this, 200);
                }
            };
            handler.post(telemetry);
            handler.advance(ORIGIN);
        }
        Object get(String name) throws Exception {
            Field field = MannequinFlight.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(flight);
        }
        void set(String name, Object value) throws Exception {
            Field field = MannequinFlight.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(flight, value);
        }
        long now(long relative) { return ORIGIN + relative + start; }
        void advance(long relative) {
            handler.advance(now(relative));
            String status = flight.uavStatus();
            if (firstActive < 0 && status.startsWith("人员居中")) firstActive = relative;
            if (!status.equals(previous)) {
                System.out.printf("STATE\t%d\t%s%n", relative, status);
                previous = status;
            }
        }
        void frame(long relative, double age, boolean confirmed, String id, double x, double y) {
            frame(relative,age,confirmed,id,x,y,.10);
        }
        void frame(long relative,double age,boolean confirmed,String id,double x,double y,double size) {
            long timestamp = now(relative);
            handler.postDelayed(() -> {
                long observed = age >= 0 && age <= UavObliqueMission.LINK_LIMIT_MS
                    ? timestamp - (long) Math.ceil(age) : 0;
                ImageFollow.Box ray = confirmed ? ImageFollow.Box.from(observed,timestamp,true,false,15,
                    .48+x,.5+y-size/2,.52+x,.5+y+size/2,1280,960,0,0,1280,960) : null;
                flight.observeUav(ray, id, observed, timestamp);
            }, timestamp - SystemClock.now);
            advance(relative);
        }
        void drone(long relative,double width) {
            long stamp=now(relative);
            handler.postDelayed(() -> {
                ImageFollow.Box box=ImageFollow.Box.from(stamp-210,stamp,false,true,15,
                    .5-width/2,.46,.5+width/2,.54,1280,960,0,0,1280,960);
                flight.observeUav(box,"selected-uav",stamp-210,stamp);
            },stamp-SystemClock.now);
            advance(relative);
        }
        void begin() {
            advance(0);
            flight.beginUav();
            advance(0);
        }
        void frames(int from, int until, int interval, double age, boolean confirmed) {
            for (int now = from; now <= until; now += interval) frame(now, age, confirmed, ID, 0, 0);
        }
        void result(String name) {
            System.out.printf(Locale.ROOT, "RESULT\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%s\t%d%n",
                name, sdk.enableRequests, sdk.releases,
                sdk.releaseAt < 0 ? -1 : sdk.releaseAt - now(0),
                sdk.holdCommands, sdk.scanCommands, sdk.movementCommands,
                flight.uavStatus(), firstActive);
        }
    }

    private static void check(boolean accepted, String message) {
        if (!accepted) throw new AssertionError(message);
    }

    private static Fixture start(String name, double age, long sdkDelay) throws Exception {
        System.out.println("CASE\t" + name);
        Fixture fixture = new Fixture(500, -35., sdkDelay);
        fixture.frame(-90, age, true, ID, 0, 0);
        fixture.begin();
        return fixture;
    }

    private static void scenarios() throws Exception {
        Fixture drone=new Fixture(500,-18.,65);
        drone.drone(-50,.09);
        drone.begin();
        for (int i=100;i<=600;i+=100) drone.drone(i,.11);
        check(drone.sdk.lastSpeed>0,"3x UAV approaches");
        drone.drone(700,.15);
        drone.drone(800,.08);
        check(drone.sdk.lastSpeed==0 && drone.sdk.releases==1 && !drone.flight.uavActive(),"3x UAV release");
        drone.result("uav_3x_box_stop");
        Fixture reached=start("box_stop",220,65);
        reached.frames(80,680,100,220,true);
        check(reached.sdk.lastSpeed>0,"approach before stop");
        reached.frame(780,220,true,ID,0,0,.15);
        reached.frames(880,1880,100,220,true);
        check(reached.sdk.lastSpeed==0 && reached.sdk.releases==1 && !reached.flight.uavActive()
              && reached.sdk.enableRequests==1,"stop once and never rearm when size shrinks");
        reached.result("box_stop");
        Fixture overhead=start("overhead_stop",220,65);
        overhead.frames(80,680,100,220,true);
        overhead.set("gimbal",new Attitude(-89.,0.,0.));
        overhead.frame(780,220,true,ID,0,0);
        check(overhead.sdk.lastSpeed==0 && overhead.sdk.releases==1,"overhead release");
        overhead.result("overhead_stop");
        Fixture near=new Fixture(500,-35.,65);
        near.frame(-50,200,true,ID,0,0,.16);
        near.begin();
        check(near.sdk.enableRequests==0,"already close cannot acquire authority");
        Fixture pending=start("stop_while_requesting",220,500);
        pending.frame(60,220,true,ID,0,0,.18);
        pending.advance(700);
        check(!pending.flight.uavActive() && pending.sdk.movementCommands==0,"late grant cannot move");
        pending.result("stop_while_requesting");

        Fixture normal = start("normal", 300, 65);
        normal.frames(80, 3200, 150, 310, true);
        check(normal.sdk.releases == 0 && normal.sdk.movementCommands > 0, "normal");
        normal.result("normal");

        Fixture rapidResume = start("three_ms_after_transport_hold", 220, 65);
        rapidResume.frames(80, 880, 100, 220, true);
        rapidResume.advance(1480);
        check(rapidResume.sdk.lastSpeed == 0 && rapidResume.flight.uavStatus().startsWith("悬停"),
              "transport hold issued zero before rapid recovery");
        rapidResume.frame(1483, 220, true, ID, 0, 0);
        check(rapidResume.sdk.lastSpeed > 0 && rapidResume.sdk.lastSpeed <= .001201,
              "actual callback path restarts gradually after only three milliseconds");
        rapidResume.result("three_ms_after_transport_hold");

        Fixture transientGap = start("short_gap", 300, 65);
        transientGap.frames(80, 980, 150, 310, true);
        transientGap.advance(1500);
        check(transientGap.sdk.releases == 0 && transientGap.sdk.lastSpeed == 0, "short gap hold");
        transientGap.frames(1580, 2700, 120, 310, true);
        check(transientGap.sdk.releases == 0 && transientGap.sdk.lastSpeed > 0, "short gap recovery");
        transientGap.result("short_gap");

        Fixture shortCover = start("same_person_occlusion", 230, 65);
        shortCover.frames(80, 880, 100, 240, true);
        shortCover.frames(980, 1780, 100, 240, false);
        check(shortCover.sdk.releases == 0 && shortCover.sdk.scanCommands == 0
              && shortCover.sdk.lastSpeed == 0, "occlusion holds without automatically scanning");
        shortCover.frames(1880, 2580, 100, 240, true);
        check(shortCover.sdk.releases == 0 && shortCover.sdk.lastSpeed > 0, "same id recovery");
        shortCover.result("same_person_occlusion");

        Fixture lost = start("return_to_original_identity", 230, 65);
        lost.frames(80, 880, 100, 240, true);
        lost.frames(980, 8780, 100, 240, false);
        check(lost.sdk.releases == 0 && lost.sdk.lastSpeed == 0 && lost.sdk.lastYaw == 0, "lost target stays holding without scanning");
        lost.frames(8880, 9380, 100, 240, true);
        check(lost.sdk.releases == 0 && lost.sdk.lastSpeed > 0, "same person resumes after an extended gap");
        lost.result("return_to_original_identity");

        Fixture permanentLoss = start("target_absent_beyond_45_seconds", 230, 65);
        permanentLoss.frames(80, 880, 100, 240, true);
        permanentLoss.frames(980, 9000, 100, 240, false);
        int scanCount = permanentLoss.sdk.scanCommands;
        permanentLoss.frames(9080, 65080, 100, 240, false);
        check(permanentLoss.sdk.releases == 0 && permanentLoss.sdk.lastSpeed == 0
                && permanentLoss.sdk.lastYaw == 0 && permanentLoss.sdk.scanCommands == scanCount,
                "permanent loss keeps holding without repeatedly scanning or expiring");
        permanentLoss.result("target_absent_beyond_45_seconds");

        Fixture disconnected = start("link_breaks_while_locked", 300, 65);
        disconnected.frames(80, 980, 150, 310, true);
        disconnected.advance(2200);
        check(disconnected.sdk.releases == 1 && disconnected.sdk.lastSpeed == 0 && disconnected.sdk.lastYaw == 0,
              "sustained link loss releases to the operator");
        disconnected.result("link_breaks_while_locked");

        Fixture betweenTicks = start("fresh_frames_between_authority_ticks", 300, 65);
        betweenTicks.frames(130, 3130, 100, 420, true);
        check(betweenTicks.firstActive >= 0 && betweenTicks.firstActive <= 230 && betweenTicks.sdk.releases == 0,
              "a fresh frame delivered between ticks must activate with confirmed authority");
        betweenTicks.result("fresh_frames_between_authority_ticks");

        Fixture delayed = start("all_frames_550_ms_during_authorization", 550, 65);
        delayed.frames(80, 480, 100, 550, true);
        check(delayed.sdk.enableRequests == 0 && delayed.sdk.movementCommands == 0,
              "stale initial observation cannot request SDK authority");
        delayed.result("all_frames_550_ms_during_authorization");

        Fixture highAgeInFlight = start("frames_550_ms_after_activation", 220, 65);
        highAgeInFlight.frames(80, 880, 100, 220, true);
        highAgeInFlight.frame(980, 550, true, ID, 0, 0);
        int commandsBeforeDelay = highAgeInFlight.sdk.movementCommands;
        highAgeInFlight.frames(1080, 3980, 100, 550, true);
        check(highAgeInFlight.sdk.releases == 0 && highAgeInFlight.sdk.movementCommands == commandsBeforeDelay
                && highAgeInFlight.flight.uavStatus().startsWith("悬停"), "hold with late frames after activation");
        highAgeInFlight.frames(4080, 4480, 100, 220, true);
        check(highAgeInFlight.sdk.releases == 0 && highAgeInFlight.sdk.lastSpeed > 0, "late frames recovered");
        highAgeInFlight.result("frames_550_ms_after_activation");

        Fixture duration = start("follow_beyond_45_seconds", 220, 65);
        duration.frames(80, 65080, 100, 220, true);
        check(duration.sdk.releases == 0 && duration.sdk.lastSpeed > 0, "follow beyond legacy duration");
        duration.result("follow_beyond_45_seconds");

        Fixture missingId = start("temporary_missing_identity", 220, 65);
        missingId.frames(80, 880, 100, 220, true);
        missingId.frame(980, 220, true, "", 0, 0);
        missingId.advance(1600);
        check(missingId.sdk.releases == 0 && missingId.sdk.lastSpeed == 0 && missingId.sdk.lastYaw == 0,
              "missing identity holds without changing target or scanning");
        missingId.frames(1680, 2180, 100, 220, true);
        check(missingId.sdk.releases == 0 && missingId.sdk.lastSpeed > 0, "original identity returns");
        missingId.result("temporary_missing_identity");

        Fixture pilotStop = start("pilot_explicit_stop", 220, 65);
        pilotStop.frames(80, 880, 100, 220, true);
        pilotStop.flight.stop("飞手停止");
        pilotStop.advance(1000);
        check(pilotStop.sdk.releases == 1 && !pilotStop.flight.uavActive(), "pilot stop releases authority");
        pilotStop.result("pilot_explicit_stop");

        Fixture noAck = start("sdk_never_acknowledges", 220, -1);
        noAck.frames(80, 3280, 100, 220, true);
        check(noAck.sdk.releases == 1 && noAck.flight.uavStatus().startsWith("等待飞控授权超时"), "SDK no ack");
        noAck.result("sdk_never_acknowledges");

        Fixture other = start("lock_identity_changes", 220, 65);
        other.frames(80, 880, 100, 220, true);
        other.frame(980, 220, true, "second-person", 0, 0);
        check(other.sdk.releases == 1 && other.flight.uavStatus().startsWith("原锁定身份已失效"), "identity swap");
        other.result("lock_identity_changes");
    }

    private static void readFrames(Path file) throws Exception {
        Fixture fixture = null;
        String name = "";
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) continue;
            String[] columns = line.split("\t", -1);
            switch (columns[0]) {
                case "CASE":
                    name = columns[1];
                    System.out.println("CASE\t" + name);
                    fixture = new Fixture(1000, Double.parseDouble(columns[2]), Long.parseLong(columns[3]));
                    break;
                case "FRAME":
                    long offset = Long.parseLong(columns[1]);
                    double age = Double.parseDouble(columns[2]);
                    boolean locked = Integer.parseInt(columns[3]) != 0;
                    // Apply the App's production normalised-coordinate conversion to recorded metadata.
                    double x = columns.length > 7 ? OverheadCheck.axisError(Double.parseDouble(columns[5]),
                        Double.parseDouble(columns[7]), Double.parseDouble(columns[9]),
                        Double.parseDouble(columns[11]), Double.parseDouble(columns[13])) : 0.;
                    double y = columns.length > 7 ? OverheadCheck.axisError(Double.parseDouble(columns[6]),
                        Double.parseDouble(columns[8]), Double.parseDouble(columns[10]),
                        Double.parseDouble(columns[12]), Double.parseDouble(columns[14])) : 0.;
                    double size=columns.length>=15?(Double.parseDouble(columns[8])-Double.parseDouble(columns[6]))
                        *Double.parseDouble(columns[10])/(Double.parseDouble(columns[14])-Double.parseDouble(columns[12])):.10;
                    fixture.frame(offset, age, locked, columns[4], x, y,size);
                    break;
                case "BEGIN": fixture.begin(); break;
                case "END":
                    fixture.advance(Long.parseLong(columns[1]));
                    fixture.result(name);
                    break;
                default: throw new IllegalArgumentException(line);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        scenarios();
        for (String path : args) readFrames(Path.of(path));
    }
}
