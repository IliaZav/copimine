package me.copimine.client;
final class PhaseIVGait {
 // Render ordinary travel using the same authored RUN/IDLE blend as phase I.
 // Committed attacks keep their IV-unique poses; cinematic and victory routing remain external.
 static ChameleonGuardianGeometry.GuardianPose sample(int id,float age,int duration,float time,float walk){
  return id==0||duration>0&&age>=duration ? PhaseOneMotion.sample(0,0,0,time,walk) : PhaseFourMotion.sample(id,age,duration,time,walk);
 }
}
