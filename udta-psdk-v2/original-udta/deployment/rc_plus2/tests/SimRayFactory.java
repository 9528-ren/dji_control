package org.udta.fieldvision;
final class SimRayFactory {
 final UavSight.Optics optics;final UavSight.PoseHistory history=new UavSight.PoseHistory();
 SimRayFactory(boolean zoom) { optics=UavSight.optics(!zoom,zoom,zoom?3.:1.,4./3); }
 void pose(long t,double p,double y,double r) { history.add(t,p,y,r); }
 UavObliqueMission.Ray ray(long t,double x,double y,long now) {
  UavObliqueMission.Ray camera=new UavObliqueMission.Ray(t,x,y,optics,null),resolved=history.resolve(camera,now);
  return resolved==null?camera:resolved;
 }
 double[] gimbal(UavObliqueMission.Ray ray,long now,double x,double y) { return history.currentErrors(ray,now); }
 boolean unresolved(UavObliqueMission.Ray ray) { return ray!=null && ray.direction==null; }
}
