"""Drive only the scripted test target from Gazebo simulation time."""
from gz.math7 import Pose3d
from gz.sim8 import Model

from gazebo_indoor.closed_world import target_pose


class TargetMotion:
    def configure(self, entity, sdf, ecm, event_mgr):
        self.model=Model(entity)
        self.kind=sdf.get_string("target_kind")
        self.case=sdf.get_string("scenario")

    def pre_update(self, info, ecm):
        if not info.paused and info.iterations%10==0:
            xyz=target_pose(self.kind,info.sim_time.total_seconds(),self.case)
            self.model.set_world_pose_cmd(ecm,Pose3d(*xyz,0,0,0))


def get_system():
    return TargetMotion()
