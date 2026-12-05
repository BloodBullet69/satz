package ink.satz;

import android.Manifest;
import android.app.Activity;
import android.os.Bundle;
import android.content.pm.PackageManager;
import android.widget.Toast;

public final class MicrophonePermission extends Activity {
    /** English only shows every text in English (Lang). */
    private final Lang.Texts texts=new Lang.Texts();
    @Override public android.content.res.Resources getResources(){return texts.of(this,super.getResources());}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){finish();return;}
        if(state==null){
            getSharedPreferences("preferences",MODE_PRIVATE).edit().putBoolean("micRequested",true).apply();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        Toast.makeText(this,results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED
            ?getString(ink.satz.keyboard.R.string.kb_mic_granted):getString(ink.satz.keyboard.R.string.kb_mic_denied),Toast.LENGTH_LONG).show();
        finish();
    }
}
