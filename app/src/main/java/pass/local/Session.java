package pass.local;

import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import java.util.Arrays;

final class Session {
    private static byte[] key;
    private static long until;
    private static final Handler timer=new Handler(Looper.getMainLooper());
    private static final Runnable timeout=Session::clear;
    private static Context app;
    private static final BroadcastReceiver off=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){clear();}
    };
    static void clear(){
        timer.removeCallbacks(timeout);
        if(key!=null)Arrays.fill(key,(byte)0);
        key=null;until=0;
    }
    static void remember(Context context,Vault v){
        if(app==null){
            app=context.getApplicationContext();
            app.registerReceiver(off,new IntentFilter(Intent.ACTION_SCREEN_OFF));
        }
        clear();key=v.key.clone();until=SystemClock.elapsedRealtime()+30000;
        timer.postDelayed(timeout,30000);
    }
    static boolean resume(Vault v){
        if(key==null)return false;
        if(SystemClock.elapsedRealtime()>=until||!app.getSystemService(PowerManager.class).isInteractive()
            ||app.getSystemService(KeyguardManager.class).isDeviceLocked()){clear();return false;}
        try{v.decrypt(key.clone(),v.file.readFully());return true;}
        catch(Exception e){clear();return false;}
    }
}
