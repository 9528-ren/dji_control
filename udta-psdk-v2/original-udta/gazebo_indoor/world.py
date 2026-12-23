"""Build a self-contained Gazebo Harmonic indoor test world."""
import math

WIDTH, HEIGHT, FPS, FOV = 480, 270, 10, 1.25
KINDS = ("drone", "cart", "mannequin")
CASES = ("occlusion", "low_light", "smear", "near", "empty")
CLASSES = {11: 4, 12: 5, 13: 5, 14: 8, 15: 5}
TARGET = 20


def part(name, xyz, size, color, shape="box", yaw=0):
    x, y, z = xyz
    rgb = " ".join(map(str, color))
    if shape == "box":
        geometry = "<box><size>" + " ".join(map(str,size)) + "</size></box>"
    else:
        geometry = "<ellipsoid><radii>" + " ".join(str(v / 2) for v in size) + "</radii></ellipsoid>"
    return f"""<visual name="{name}"><pose>{x} {y} {z} 0 0 {yaw}</pose>
      <geometry>{geometry}</geometry><material><ambient>{rgb} 1</ambient>
      <diffuse>{rgb} 1</diffuse></material></visual>"""


def model(name, pose, visuals, label=None):
    annotation = (f'<plugin filename="gz-sim-label-system" name="gz::sim::systems::Label">'
                  f'<label>{label}</label></plugin>') if label is not None else ""
    return (f'<model name="{name}"><static>true</static><pose>{pose}</pose>'
            f'<link name="body">{visuals}</link>{annotation}</model>')


def target(kind):
    gray, black, blue = (.48,.50,.53), (.10,.11,.13), (.32,.42,.54)
    if kind == "drone":
        pieces=[part("shell",(0,0,0),(.35,.43,.18),gray,"ellipsoid")]
        for i,(x,y) in enumerate(((.22,.30),(.22,-.30),(-.22,.30),(-.22,-.30))):
            pieces.extend((part(f"arm{i}",(x/2,y/2,0),(.42,.045,.04),black,yaw=math.atan2(y,x)),
                           part(f"hub{i}",(x,y,.03),(.10,.10,.07),gray,"ellipsoid"),
                           part(f"rotor{i}",(x,y,.08),(.27,.065,.022),black,yaw=i*.9)))
    elif kind=="cart":
        pieces=[part("chassis",(0,0,0),(.55,.82,.37),gray),
                part("cover",(0,0,.22),(.40,.66,.13),blue)]
        for i,(x,y) in enumerate(((.25,.26),(.25,-.26),(-.25,.26),(-.25,-.26))):
            pieces.append(part(f"wheel{i}",(x,y,-.23),(.19,.24,.25),black,"ellipsoid"))
    else:
        skin=(.74,.63,.51)
        pieces=[part("head",(0,0,.66),(.23,.23,.29),skin,"ellipsoid"),
                part("torso",(0,0,.25),(.29,.43,.63),blue,"ellipsoid")]
        for i,y in enumerate((-.18,.18)):
            pieces.extend((part(f"arm{i}",(0,y*1.45,.12),(.12,.13,.59),skin,"ellipsoid"),
                           part(f"leg{i}",(0,y*.64,-.39),(.16,.18,.86),gray,"ellipsoid"),
                           part(f"shoe{i}",(.065,y*.64,-.77),(.26,.18,.13),black)))
    return model("target","8 0 1 0 0 0","".join(pieces),TARGET)


def positions(kind,case,index):
    t=index/FPS
    z={"drone":1.9,"cart":.36,"mannequin":.845}[kind]
    x=7.6+.48*math.sin(1.4*t)
    y=-3.3+6.6*min(t/3.9,1)
    if kind=="drone" and case=="near":
        z+=.6*math.sin(1.5*t)
    height=1.10 if case=="near" else 1.65
    return {"target":(x,y,z), "observer":(0,.28*math.sin(t) if case=="near" else 0,height)}


def world(kind,case,amodal=False):
    ambient=".10 .10 .11" if case=="low_light" else ".56 .57 .6"
    systems={"physics":"Physics","user-commands":"UserCommands","scene-broadcaster":"SceneBroadcaster","sensors":"Sensors"}
    plugins="".join(f'<plugin filename="gz-sim-{key}-system" name="gz::sim::systems::{value}">'
                    f'{"<render_engine>ogre2</render_engine>" if key=="sensors" else ""}</plugin>'
                    for key,value in systems.items())
    def solid(name, xyz, size, color, label=None):
        return model(name,"0 0 0 0 0 0",part("surface",xyz,size,color),label)
    room=[]
    if not amodal:
        room += [solid("floor",(6,0,-.1),(17,13,.2),(.48,.48,.46)),
                 solid("back",(13,0,2.2),(.16,13,4.4),(.63,.63,.58)),
                 solid("left",(6,6.5,2.2),(14,.15,4.4),(.55,.59,.57)),
                 solid("right",(6,-6.5,2.2),(14,.15,4.4),(.58,.61,.65)),
                 solid("ceiling",(6,0,4.45),(17,13,.14),(.83,.82,.80)),
                 solid("column",(4.8,0,2.2),(.70,.74,4.4),(.45,.48,.48),11),
                 solid("crate_a",(5.1,2.8,.68),(1.2,1.23,1.36),(.55,.34,.18),12),
                 solid("crate_b",(8.6,-4.4,.8),(1.38,1.29,1.6),(.45,.29,.19),13)]
        barrier=part("rail",(4.1,-2.4,.95),(.065,1.3,.09),(.78,.55,.22))
        for y in (-3.02,-1.78):
            barrier+=part(f"post{y}",(4.1,y,.45),(.065,.065,.95),(.78,.55,.22))
        room.append(model("rail","0 0 0 0 0 0",barrier,14))
        if case=="near":
            room.append(solid("near_crate",(1.9,-.72,.37),(.38,.43,.74),(.50,.36,.26),15))
    camera = f"""<horizontal_fov>{FOV}</horizontal_fov><image><width>{WIDTH}</width><height>{HEIGHT}</height>
        <format>R8G8B8</format></image><clip><near>0.15</near><far>25</far></clip>"""
    types=[("labels","segmentation","<segmentation_type>semantic</segmentation_type>")]
    if not amodal:
        types.extend([("rgb","camera",""),("depth","depth_camera","")])
    sensors="".join(f'<sensor name="{name}" type="{typ}"><topic>/indoor/{name}</topic>'
                    f'<always_on>true</always_on><update_rate>{FPS}</update_rate>'
                    f'<camera>{camera}{extra}</camera></sensor>' for name,typ,extra in types)
    lighting="" if case=="low_light" else """<light name="key" type="directional">
      <diffuse>.55 .54 .5 1</diffuse><specular>.05 .05 .05 1</specular><direction>.4 -.3 -1</direction>
      <cast_shadows>false</cast_shadows></light>"""
    return f"""<sdf version="1.10"><world name="indoor">
    {plugins}
    <physics name="step" type="ignored"><max_step_size>0.001</max_step_size><real_time_factor>1</real_time_factor></physics>
    <scene><ambient>{ambient} 1</ambient><background>.5 .5 .5 1</background></scene>
    {lighting}
    {''.join(room)}
    {target(kind) if case!="empty" else ""}
    <model name="observer"><static>true</static><pose>0 0 1.65 0 0 0</pose>
    <link name="camera">{sensors}</link></model></world></sdf>"""
