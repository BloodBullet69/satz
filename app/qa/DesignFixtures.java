package ink.satz;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;

/**
 * Design QA only (dedicated emulator). Everything here is SYNTHETIC and exists only in the test package; the app
 * itself never contains demo data. Never run on a personal device.
 *
 *   -e mode design-touch-seed     seed synthetic per-key calibration (Vault "touch"), 3 practice sentences
 *   -e mode design-touch-clean    remove all touch calibration
 *   -e mode design-theme-matrix   set the internal app theme preference to "matrix"
 *   -e mode design-theme-satz     reset the app theme preference
 *   -e mode design-insights -e hold 90
 *        install a synthetic Insights.Source (touch histograms, daily log, last decision, engine counts) in the app process,
 *        open Settings and keep the process alive for <hold> seconds for screenshots. Start WITHOUT -w:
 *        adb shell am instrument -e mode design-insights -e hold 90 ink.satz.test/ink.satz.DesignFixtures
 */
public class DesignFixtures extends Instrumentation {
    String mode;int hold;
    @Override public void onCreate(Bundle b){super.onCreate(b);mode=b.getString("mode","");try{hold=Integer.parseInt(b.getString("hold","60"));}catch(NumberFormatException e){hold=60;}start();}
    @Override public void onStart(){
        Bundle out=new Bundle();int status=Activity.RESULT_CANCELED;
        try{
            SharedPreferences prefs=getTargetContext().getSharedPreferences("preferences",0);
            Vault[] vault={null};runOnMainSync(()->vault[0]=Vault.get(getTargetContext()));
            for(int i=0;i<100;i++){boolean[] ready={false};runOnMainSync(()->ready[0]=vault[0].ready);if(ready[0])break;SystemClock.sleep(50);}
            if(mode.equals("design-touch-seed")){
                String base="DE/46/1/10/";String keys="qwertzuiopasdfghjklyxcvbnm";
                for(int prompt=1;prompt<=3;prompt++){
                    Map<String,double[]> totals=new HashMap<>();
                    for(int i=0;i<keys.length();i++){
                        char k=keys.charAt(i);if(prompt==3&&"pmlb".indexOf(k)>=0)continue;
                        double mean=.11-.022*position(k)+.01*Math.sin(i*1.7);
                        totals.put(base+k,new double[]{8,8*mean});
                    }
                    int id=900001+prompt;runOnMainSync(()->vault[0].confirmTouches(totals,id));
                }
            }else if(mode.equals("design-touch-clean")){
                runOnMainSync(()->vault[0].clear("touch"));
            }else if(mode.equals("design-theme-matrix")){
                prefs.edit().putString("uiTheme","matrix").commit();
            }else if(mode.equals("design-theme-satz")){
                prefs.edit().remove("uiTheme").commit();
            }else if(mode.equals("design-insights")){
                Insights.source=new Synthetic();
                startActivitySync(new Intent(getTargetContext(),Settings.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
                SystemClock.sleep(hold*1000L);
                Insights.source=new Insights.Stub();
            }else throw new IllegalArgumentException("unknown mode "+mode);
            runOnMainSync(()->vault[0].flush());SystemClock.sleep(400);
            out.putString("result","{\"mode\":\""+mode+"\",\"ok\":true}");status=Activity.RESULT_OK;
        }catch(Throwable e){out.putString("result","{\"error\":\""+e+"\"}");}
        finish(status,out);
    }
    /** Column of a QWERTZ letter (0 = left edge, 9 = right edge). */
    static double position(char k){
        String[] rows={"qwertzuiop","asdfghjkl","yxcvbnm"};double[] offset={0,.5,1.45};
        for(int r=0;r<3;r++){int i=rows[r].indexOf(k);if(i>=0)return offset[r]+i;}
        return 4.5;
    }

    /** SYNTHETIC insights for screenshots only. */
    static final class Synthetic implements Insights.Source {
        public Insights.TouchStats touchStats(Context c,String profile){
            Map<String,Insights.KeyStats> keys=new HashMap<>();String letters="qwertzuiopasdfghjklyxcvbnm";
            for(int i=0;i<letters.length();i++){
                char k=letters.charAt(i);double col=position(k);
                int n=(int)(40+120*Math.abs(Math.sin(i*2.3)));if("qpyx".indexOf(k)>=0)n=18;
                float mx=(float)(.10-.02*col),my=(float)(.06+.03*Math.cos(i)),vx=.018f,vy=.022f;
                float[] bins=new float[Insights.KeyStats.COLS*Insights.KeyStats.ROWS];
                for(int y=0;y<Insights.KeyStats.ROWS;y++)for(int x=0;x<Insights.KeyStats.COLS;x++){
                    float bx=((x+.5f)/Insights.KeyStats.COLS*2-1)*Insights.KeyStats.EXTENT,by=((y+.5f)/Insights.KeyStats.ROWS*2-1)*Insights.KeyStats.EXTENT;
                    bins[y*Insights.KeyStats.COLS+x]=(float)(n*Math.exp(-((bx-mx)*(bx-mx)/(2*vx)+(by-my)*(by-my)/(2*vy)))/12);
                }
                keys.put(String.valueOf(k),new Insights.KeyStats(n,mx,my,vx,vy,bins));
            }
            return new Insights.TouchStats("DE/46/1/10",keys);
        }
        public List<String> touchProfiles(Context c){return Collections.singletonList("DE/46/1/10");}
        public Insights.LearningDailyLog dailyLog(Context c,int days){
            int[] a=new int[days],b=new int[days],u=new int[days],w=new int[days],t=new int[days];
            for(int i=0;i<days;i++){a[i]=(int)(30+i*2.2+8*Math.sin(i*.9));b[i]=(int)(6+3*Math.sin(i*.7));u[i]=i%4==0?1:0;w[i]=i%3==0?2:1;t[i]=(int)(20+15*Math.abs(Math.sin(i*.5)));}
            return new Insights.LearningDailyLog(java.time.LocalDate.now().toEpochDay()-days+1,a,b,u,w,t);
        }
        public Insights.CorrectionDecision lastDecision(){
            LinkedHashMap<String,String> s=new LinkedHashMap<>();s.put("fuzzy","evaluated");s.put("touch","evaluated");s.put("personal-errors","available");s.put("context","not-available");
            return new Insights.CorrectionDecision("Pershmokeiz",Arrays.asList(new Insights.Candidate("Persönlichkeit",.78f),new Insights.Candidate("Persönlichkeiten",.43f),new Insights.Candidate("Persönlich",.28f)),
                false,"below-threshold",8.4,s,System.currentTimeMillis());
        }
        public Insights.EngineStats engine(Context c){
            // Two weeks of shadow counters in which the strip with learning gets a little better day by day.
            int days=WordMemory.SHADOW_DAYS;int[][] shadow=new int[days][WordMemory.SHADOW];
            for(int d=days-14;d<days;d++){int n=90+(int)(30*Math.sin(d*1.3));double lift=.05+.012*(d-(days-14));
                for(int k=0;k<3;k++){double general=k==0?.10:k==1?.34:.55,personal=Math.min(.95,general+lift*(k+1)*.6);
                    int both=(int)(n*general*.92),onlyGeneral=(int)(n*general)-both,onlyPersonal=(int)(n*personal)-both-onlyGeneral;
                    shadow[d][k*4+WordMemory.BOTH]=both;shadow[d][k*4+WordMemory.GENERAL]=onlyGeneral;shadow[d][k*4+WordMemory.PERSONAL]=onlyPersonal;shadow[d][k*4+WordMemory.NEITHER]=n-both-onlyGeneral-onlyPersonal;}
            }
            return new Insights.EngineStats(4200,640,2900,Vault.day()-days+1,shadow);
        }
    }
}
