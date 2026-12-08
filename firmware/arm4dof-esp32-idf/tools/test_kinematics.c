#include <stdio.h>
#include <math.h>
#include "kinematics.h"
int main(void){
    const float t[][4]={{140,100,146,23},{140,120,149,25},{120,54,89,23},{120,65,108,23},{120,115,138,43},{110,40,70,30},{110,75,101,38},{110,110,125,52},{100,45,71,37},{100,100,116,56},{90,90,102,57},{80,60,66,51},{80,90,88,65},{70,75,67,61},{70,100,84,74},{60,60,50,61},{60,90,65,71},{50,100,58,77},{50,90,54,70},{40,100,46,74},{40,90,40,68}};
    printf("FK check (meas vs model) and IK round trip from HOME guess\n");
    double sx=0,sz=0,sen=0,shn=0; int n=21,okc=0;
    for(int i=0;i<n;i++){
        kin_point_t p=kin_fk(t[i][0],t[i][1]);
        kin_servo_t g={90,90},o; kin_point_t tg={t[i][2],t[i][3]};
        bool ok=kin_ik(tg,g,&o,1.0f); okc+=ok;
        kin_point_t q=kin_fk(o.elbow,o.shoulder);
        printf("E%3.0f H%3.0f meas(%3.0f,%3.0f) fk(%5.1f,%5.1f) | IK->E%6.1f H%6.1f %s resid %.2f mm\n",
          t[i][0],t[i][1],t[i][2],t[i][3],p.x,p.z,o.elbow,o.shoulder,ok?"ok":"UNREACH",hypotf(tg.x-q.x,tg.z-q.z));
        sx+=(p.x-t[i][2])*(p.x-t[i][2]); sz+=(p.z-t[i][3])*(p.z-t[i][3]);
    }
    printf("FK RMS X %.1f Z %.1f mm | IK converged %d/%d\n",sqrt(sx/n),sqrt(sz/n),okc,n);
    kin_chain_t ch; kin_fk_chain(90,90,0,&ch);
    const char *nm[5]={"A","D","C","E","F"}; char buf[256];
    printf("\nHOME chain (world frame, mm):\n");
    for(int i=0;i<5;i++) printf("%s = (%.1f, %.1f, %.1f)\n",nm[i],ch.W[i].m[0][3],ch.W[i].m[1][3],ch.W[i].m[2][3]);
    kin_mat4_format(&ch.W[4],buf,sizeof buf); printf("W[F]:\n%s",buf);
    kin_fk_chain(90,90,30,&ch); printf("base +30 deg -> F = (%.1f, %.1f, %.1f)\n",ch.W[4].m[0][3],ch.W[4].m[1][3],ch.W[4].m[2][3]);
    // clamp check: unreachable target must stay inside safe range
    kin_servo_t o; bool ok=kin_ik((kin_point_t){400,300},(kin_servo_t){90,90},&o,1.0f);
    printf("far target: reachable=%d -> E%.1f H%.1f (must be inside %g-%g / %g-%g)\n",ok,o.elbow,o.shoulder,KIN_ELBOW_MIN,KIN_ELBOW_MAX,KIN_SHOULDER_MIN,KIN_SHOULDER_MAX);
    return 0;
}
