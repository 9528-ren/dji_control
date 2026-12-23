"""Local four-rotor Gazebo model for indoor closed-loop validation."""
from itertools import product

NAMESPACE = "indoor_follower"
VELOCITY_TOPIC = f"/{NAMESPACE}/cmd_vel"
ODOMETRY_TOPIC = f"/model/{NAMESPACE}/odometry"


def multicopter(pose="0 0 1.55 0 0 0", sensors=""):
    """Return an SDF model whose only flight input is a body-frame Twist."""
    links, motors, rotors = [], [], []
    for index, (sx, sy) in enumerate(product((-1, 1), repeat=2)):
        name = f"rotor_{index}"
        direction = sx * sy
        turning = "ccw" if direction == 1 else "cw"
        links.append(f"""
<link name="{name}"><pose>{sx * .21} {sy * .21} .045 0 0 0</pose>
  <inertial><mass>.024</mass><inertia>
    <ixx>.00008</ixx><iyy>.00008</iyy><izz>.00016</izz>
  </inertia></inertial>
  <visual name="rotor"><geometry><cylinder><radius>.115</radius><length>.02</length></cylinder></geometry>
    <material><diffuse>.16 .18 .24 1</diffuse></material>
  </visual>
</link>
<joint name="{name}_joint" type="revolute"><parent>base_link</parent><child>{name}</child>
  <axis><xyz>0 0 1</xyz><limit><lower>-1e16</lower><upper>1e16</upper></limit></axis>
</joint>""")
        motors.append(f"""
<plugin filename="gz-sim-multicopter-motor-model-system" name="gz::sim::systems::MulticopterMotorModel">
  <robotNamespace>{NAMESPACE}</robotNamespace>
  <jointName>{name}_joint</jointName><linkName>{name}</linkName><turningDirection>{turning}</turningDirection>
  <timeConstantUp>.0125</timeConstantUp><timeConstantDown>.025</timeConstantDown>
  <maxRotVelocity>850</maxRotVelocity><motorConstant>8.54858e-06</motorConstant>
  <momentConstant>.016</momentConstant><actuator_number>{index}</actuator_number>
  <rotorDragCoefficient>8.06428e-05</rotorDragCoefficient><rollingMomentCoefficient>1e-06</rollingMomentCoefficient>
  <rotorVelocitySlowdownSim>10</rotorVelocitySlowdownSim><motorType>velocity</motorType>
</plugin>""")
        rotors.append(f"""<rotor><jointName>{name}_joint</jointName><forceConstant>8.54858e-06</forceConstant>
  <momentConstant>.016</momentConstant><direction>{direction}</direction></rotor>""")
    return f"""
<model name="{NAMESPACE}"><pose>{pose}</pose>
<link name="base_link">
  <inertial><mass>1.0</mass><inertia>
    <ixx>.023</ixx><iyy>.023</iyy><izz>.039</izz>
  </inertia></inertial>
  <collision name="envelope"><geometry><box><size>.66 .66 .20</size></box></geometry></collision>
  <visual name="body"><geometry><box><size>.34 .34 .12</size></box></geometry>
    <material><diffuse>.14 .52 .84 1</diffuse></material>
  </visual>
  <sensor name="contact" type="contact"><always_on>true</always_on>
    <topic>/{NAMESPACE}/contacts</topic><contact><collision>envelope</collision></contact>
  </sensor>
  {sensors}
</link>
{''.join(links)}
{''.join(motors)}
<plugin filename="gz-sim-multicopter-control-system" name="gz::sim::systems::MulticopterVelocityControl">
  <robotNamespace>{NAMESPACE}</robotNamespace><commandSubTopic>cmd_vel</commandSubTopic><comLinkName>base_link</comLinkName>
  <velocityGain>2.7 2.7 2.7</velocityGain><attitudeGain>2 3 .15</attitudeGain>
  <angularRateGain>.4 .52 .18</angularRateGain><maximumLinearAcceleration>2 2 2</maximumLinearAcceleration>
  <rotorConfiguration>{''.join(rotors)}</rotorConfiguration>
</plugin>
<plugin filename="gz-sim-odometry-publisher-system" name="gz::sim::systems::OdometryPublisher">
  <dimensions>3</dimensions><odom_publish_frequency>50</odom_publish_frequency>
</plugin>
</model>"""
