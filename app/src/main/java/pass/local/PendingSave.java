package pass.local;

import android.content.*;
import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

final class PendingSave {
    static final long TTL=900000L;
    static final String PREFIX="lp2-save-";
    static KeyStore store() throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;
    }
    static AtomicFile file(Context c,String id){
        if(!id.matches("lp2-save-[0-9]+-[a-f0-9-]{36}"))throw new IllegalArgumentException();
        return new AtomicFile(new File(c.getNoBackupFilesDir(),id));
    }
    static synchronized void drop(Context c,String id){
        file(c,id).delete();
        try{store().deleteEntry(id);}catch(Exception ignored){}
    }
    static boolean expired(String id){
        long age=System.currentTimeMillis()-Long.parseLong(id.split("-")[2]);return age<0||age>=TTL;
    }
    static synchronized String next(Context c){
        String[] names=c.getNoBackupFilesDir().list();if(names==null)return null;
        Arrays.sort(names);String latest=null;
        for(String id:names)if(id.matches("lp2-save-[0-9]+-[a-f0-9-]{36}")){
            if(expired(id))drop(c,id);else latest=id;
        }
        return latest;
    }
    static synchronized String put(Context c,String pkg,String sig,String site,String user,String pass)throws Exception{
        next(c);
        String id=PREFIX+System.currentTimeMillis()+"-"+UUID.randomUUID();
        try{
            KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(id,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding")
                .setKeyValidityEnd(new Date(System.currentTimeMillis()+TTL)).build());
            Cipher box=Vault.cipher();box.init(Cipher.ENCRYPT_MODE,gen.generateKey());
            byte[] bytes=new JSONArray().put(pkg).put(sig).put(site).put(user).put(pass).toString().getBytes("UTF-8");
            Vault.write(file(c,id),Vault.join(box.getIV(),box.doFinal(bytes)));
            Context app=c.getApplicationContext();
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->drop(app,id),TTL);
            return id;
        }catch(Exception e){drop(c,id);throw e;}
    }
    static synchronized JSONArray read(Context c,String id)throws Exception{
        if(expired(id))throw new IOException();
        byte[] bytes=file(c,id).readFully();Cipher box=Vault.cipher();
        box.init(Cipher.DECRYPT_MODE,store().getKey(id,null),new GCMParameterSpec(128,bytes,0,12));
        return new JSONArray(new String(box.doFinal(bytes,12,bytes.length-12),"UTF-8"));
    }
    final Screen s;
    final String id;
    String pkg,sig,domain,user,password,label;
    PendingSave(Screen screen,String token){s=screen;id=token;}
    boolean valid()throws Exception{
        return !expired(id)&&file(s,id).getBaseFile().exists()&&Fill.signature(s,pkg).equals(sig)
            &&(domain.isEmpty()||Fill.trusted(s,pkg,sig));
    }
    void start(){
        try{
            JSONArray a=read(s,id);pkg=a.getString(0);sig=a.getString(1);domain=a.getString(2);
            user=a.getString(3).trim();password=a.getString(4);
            if(!valid())throw new SecurityException();
            label=domain.isEmpty()?s.getPackageManager().getApplicationLabel(s.getPackageManager().getApplicationInfo(pkg,0)).toString():domain;
            if(!user.isEmpty()){resolve();return;}
            s.page("补充登录账号",this::cancel);s.note(label+" · "+(domain.isEmpty()?pkg:domain));
            s.note("登录页只提供了密码，请补充账号后保存。");
            android.widget.EditText field=s.field("用户名、手机或邮箱",false);
            s.primary("保存",()->{user=field.getText().toString().trim();if(user.isEmpty())s.toast("请输入账号");else resolve();});
            s.secondary("放弃保存",this::cancel);
        }catch(Exception e){error("保存请求过期或来源无法验证，请重新登录。");}
    }
    void resolve(){
        List<Integer> matches=new ArrayList<>();
        for(int i=0;i<s.v.rows.length();i++){
            JSONObject r=s.v.rows.optJSONObject(i);
            if(Records.linked(r,pkg,sig,domain)&&user.equals(r.optString("user"))){
                if(password.equals(r.optString("pass"))){done("已在密码库中");return;}
                matches.add(i);
            }
        }
        if(matches.isEmpty()){commit(-1);return;}
        s.page("更新已有密码？",this::cancel);s.note(label+" · "+user);
        for(int i:matches)s.primary("更新 "+s.v.rows.optJSONObject(i).optString("name"),()->commit(i));
        s.secondary("保留原密码",this::cancel);
    }
    void commit(int index){
        try{
            if(!valid())throw new SecurityException();
            JSONArray rows=new JSONArray(s.v.rows.toString());
            JSONObject r=index<0?new JSONObject().put("name",label).put("user",user)
                .put("pkg",domain.isEmpty()?pkg:"").put("sig",domain.isEmpty()?sig:"").put("sites",domain):rows.getJSONObject(index);
            Records.update(new JSONObject(r.toString()),r.put("pass",password));
            if(index<0)rows.put(r);
            s.v.save(rows);
            if(!Arrays.equals(s.v.snapshot,s.v.file.readFully()))throw new IOException();
            done(index<0?"已保存":"密码已更新");
        }catch(Exception e){error("未确认写入，请重新打开 LocalPass 重试。");}
    }
    void error(String msg){
        s.page("未能保存",this::leave);s.note(msg);s.secondary("关闭",this::leave);s.secondary("放弃此请求",this::cancel);
    }
    void leave(){if(s.filling())s.finish();else ((Main)s).showVault();}
    void cancel(){drop(s,id);leave();}
    void done(String text){
        drop(s,id);
        if(s.filling()){s.page(text,null);s.note(label+" · "+user);s.timer.postDelayed(s::finish,1100);}
        else{((Main)s).showVault();s.toast(text+" · "+label);}
    }
}
