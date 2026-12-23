"""Check that the Gazebo quadrotor moves in response to velocity commands."""
import json
import os
from pathlib import Path
from threading import Event
from time import monotonic, sleep
from uuid import uuid4

from gz.msgs10 import boolean_pb2, odometry_pb2, twist_pb2, world_control_pb2
from gz.transport13 import Node

from .capture import server
from .vehicle import ODOMETRY_TOPIC, VELOCITY_TOPIC, multicopter


def main():
    directory = Path("output/gazebo_indoor/vehicle_check").resolve()
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / "vehicle.sdf"
    path.write_text(f"""<sdf version="1.10"><world name="indoor">
<plugin filename="gz-sim-physics-system" name="gz::sim::systems::Physics"/>
<physics name="test" type="ignored"><max_step_size>.001</max_step_size>
  <real_time_factor>1</real_time_factor></physics>
{multicopter()}
</world></sdf>""")
    os.environ["GZ_PARTITION"] = "udta_" + uuid4().hex
    node = Node()
    sample = {}
    received = Event()

    def read(message):
        p = message.pose.position
        stamp = message.header.stamp
        sample.update(x=p.x, y=p.y, z=p.z, t=stamp.sec + stamp.nsec/1e9)
        received.set()

    node.subscribe(odometry_pb2.Odometry, ODOMETRY_TOPIC, read)
    pub = node.advertise(VELOCITY_TOPIC, twist_pb2.Twist)
    start = monotonic()
    with server(path):
        while not pub.has_connections():
            if monotonic()-start > 12:
                raise TimeoutError("Gazebo velocity subscriber unavailable")
            sleep(.05)
        cmd = twist_pb2.Twist()
        pub.publish(cmd)
        control = world_control_pb2.WorldControl(pause=False)
        ok, response = node.request("/world/indoor/control", control, type(control), boolean_pb2.Boolean, 3000)
        if not ok or not response.data or not received.wait(timeout=5):
            raise RuntimeError("Unable to start Gazebo dynamics and receive odometry")

        def hold(vx, duration):
            cmd.linear.x = vx
            end = sample["t"]+duration
            deadline = monotonic()+duration+10
            while sample["t"]<end:
                if monotonic()>deadline:
                    raise TimeoutError("Simulation clock stopped")
                pub.publish(cmd)
                sleep(.035)
            return dict(sample)

        hover = hold(0, 1)
        moving = hold(.55, 3)
        settled = hold(0, 2)
        if moving["x"]-hover["x"] < .70 or abs(settled["z"]-hover["z"]) > .20:
            raise AssertionError(f"Unexpected dynamics: {hover}, {moving}, {settled}")
    result = dict(hover=hover, moving=moving, settled=settled)
    (directory/"motion.json").write_text(json.dumps(result, indent=2)+"\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
