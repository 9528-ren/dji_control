"""Gazebo worlds with physical static obstacles and a sensor-equipped follower."""
import math

from .vehicle import multicopter
from .world import model, part, target, WIDTH, HEIGHT

FOV = 1.57
FPS = 10
CAMERA_OFFSET = .34
CAMERA_PITCH = .14
ALTITUDE = 1.55
SOLIDS = {
    "floor": ((8, 0, -.1), (20, 10, .2), (.57, .57, .54)),
    "ceiling": ((8, 0, 3.9), (20, 10, .15), (.8, .8, .78)),
    "left_wall": ((8, 4.8, 1.9), (20, .15, 4.0), (.68, .68, .65)),
    "right_wall": ((8, -4.8, 1.9), (20, .15, 4.0), (.65, .65, .62)),
    "far_wall": ((17, 0, 1.9), (.15, 10, 4.0), (.68, .68, .64)),
    "pillar": ((4.65, 1.02, 1.9), (.72, .72, 3.8), (.75, .57, .36)),
    "crate": ((7.6, -1.55, .82), (1.1, 1.2, 1.64), (.52, .49, .42)),
    "rail": ((10.1, 2.9, 1.57), (.13, 1.55, .14), (.84, .63, .37)),
}


def scene_solids(case):
    if case=="box":
        return {**SOLIDS, "pillar": ((7.,-2.85,1.9),(.72,.72,3.8),(.75,.57,.36)),
                "crate": ((4.65,1.02,.9),(.82,.78,1.80),(.52,.49,.42))}
    if case=="rail":
        return {**SOLIDS, "pillar": ((7.,-2.85,1.9),(.72,.72,3.8),(.75,.57,.36)),
                "rail": ((4.65,1.02,1.55),(.14,1.17,.14),(.84,.63,.37)),
                "rail_left_post": ((4.65,1.56,.88),(.14,.14,1.76),(.84,.63,.37)),
                "rail_right_post": ((4.65,.48,.88),(.14,.14,1.76),(.84,.63,.37))}
    return SOLIDS


def target_pose(kind, t, case):
    height = {"drone": 1.43, "cart": .37, "mannequin": .85}[kind]
    x = 3.4 + .36 * max(0., t-2)
    y = 1.70 + .22 * math.sin(.18 * t)
    if case == "rail":
        y+=.42
    if case == "turn":
        y += .52 * math.sin(.42 * t)
    if kind == "drone" and case == "turn":
        height += .18 * math.sin(.55 * t)
    return x, y, height


def world(kind, case):
    def solid(name, xyz, size, color):
        geometry = " ".join(map(str, size))
        pose = " ".join(map(str, (*xyz, 0, 0, 0)))
        # Local-coordinate visual and collision geometry share dimensions.
        return model(name, pose, part("surface", (0,0,0), size, color)).replace(
            "</link>", f'<collision name="surface"><geometry><box><size>{geometry}</size></box></geometry></collision></link>'
        )

    room = "".join(solid(name,*spec) for name,spec in scene_solids(case).items())
    subject = target(kind)
    pose = " ".join(map(str, (*target_pose(kind, 0., case), 0, 0, 0)))
    subject = subject.replace("<pose>8 0 1 0 0 0</pose>",f"<pose>{pose}</pose>")
    subject = subject.replace("</model>", f"""
      <plugin filename="gz-sim-python-system-loader-system" name="gz::sim::systems::PythonSystemLoader">
        <module_name>gazebo_indoor.target_motion</module_name>
        <target_kind>{kind}</target_kind><scenario>{case}</scenario>
      </plugin></model>""")
    image = f"""<horizontal_fov>{FOV}</horizontal_fov>
    <image><width>{WIDTH}</width><height>{HEIGHT}</height><format>R8G8B8</format></image>
    <clip><near>.15</near><far>18</far></clip>"""
    sensors = "".join(
        f'<sensor name="{key}" type="{typ}"><pose>{CAMERA_OFFSET} 0 0 0 {CAMERA_PITCH} 0</pose>'
        f'<always_on>true</always_on><update_rate>{FPS}</update_rate><topic>/closed/{key}</topic>'
        f'<camera>{image}</camera></sensor>' for key,typ in (("rgb","camera"),("depth","depth_camera"))
    )
    systems = {"physics":"Physics", "user-commands":"UserCommands", "scene-broadcaster":"SceneBroadcaster",
               "contact":"Contact", "sensors":"Sensors"}
    plugins = "".join(
        f'<plugin filename="gz-sim-{key}-system" name="gz::sim::systems::{name}">'
        f'{"<render_engine>ogre2</render_engine>" if key=="sensors" else ""}</plugin>'
        for key,name in systems.items()
    )
    ambient = ".34 .35 .38" if case == "dim" else ".60 .60 .63"
    return f"""<sdf version="1.10"><world name="indoor">{plugins}
<physics name="test" type="ignored"><max_step_size>.001</max_step_size><real_time_factor>1</real_time_factor></physics>
<scene><ambient>{ambient} 1</ambient><background>.5 .5 .5 1</background></scene>
<light name="fill" type="directional"><direction>.4 -.3 -1</direction><diffuse>.33 .32 .31 1</diffuse>
<cast_shadows>false</cast_shadows></light>
{room}{subject}{multicopter("0 .9 1.55 0 0 0",sensors)}
</world></sdf>"""
