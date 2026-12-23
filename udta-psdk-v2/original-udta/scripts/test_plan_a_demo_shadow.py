import unittest
from scripts.plan_a_demo_shadow import replay, segments


def sample(ms, obs=800, rx=900, **changes):
    data = dict(track_id="a", control_mode="person_distance", in_air=True, motors_on=True,
                failsafe=False, authority="MSDK", rc_mode="P", observation_at_ms=obs,
                visual_packet_received_at_ms=rx, controller_decision="tracking",
                world_los_currently_valid=True)
    data.update(changes)
    return ms*1000000, data


class ShadowTest(unittest.TestCase):
    def test_no_future_or_duplicate_refresh(self):
        ticks, updates = replay([sample(1000), sample(1111, rx=1100), sample(1300)])
        self.assertEqual([t[1] for t in ticks], ["eligible"]*5+["gap", "age"])
        self.assertEqual(len(updates), 1)

    def test_loss_then_repeated_or_older_observation(self):
        ticks, _ = replay([sample(1000), sample(1001, world_los_currently_valid=False),
                           sample(1055), sample(1110, 790), sample(1200, 980, 1150)])
        self.assertEqual([t[1] for t in ticks], ["eligible","los","los","regression","eligible"])

    def test_release_latches(self):
        for fields in (dict(track_id="b"), dict(authority="RC"), dict(failsafe=True)):
            ticks, _ = replay([sample(1000),sample(1050, **fields),sample(1100,950,1050)])
            self.assertEqual(ticks[-1][1], "release")

    def test_segment_exit_and_bad_clock(self):
        rows = [dict(event="flight_command", elapsed_ns=t, detail=d)
                for t,d in [sample(1000, 990, 1050), (1001000000, {}), sample(1100)]]
        groups = list(segments(rows))
        self.assertEqual(len(groups), 2)
        self.assertEqual(replay(groups[0])[0][0][1], "timestamp")
