package pass.local;

import android.content.Context;
import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

final class Vault {
    static final SecureRandom random = new SecureRandom();
    static final String alias = "LocalPass.bio.v2";
    final AtomicFile file, bio;
    byte[] key, salt, snapshot;
    JSONArray rows;
    Vault(Context c) {
        file = new AtomicFile(new File(c.getNoBackupFilesDir(),"vault-v2"));

        bio = new AtomicFile(new File(c.getNoBackupFilesDir(),"quick-v2"));
    }
    static byte[] join(byte[] a, byte[] b) {
        byte[] out=Arrays.copyOf(a,a.length+b.length);
        System.arraycopy(b,0,out,a.length,b.length);
        return out;
    }
    static void write(AtomicFile f,byte[] data) throws IOException {
        FileOutputStream stream=f.startWrite();
        try {
            stream.write(data);
            f.finishWrite(stream);
        } catch(IOException e) { f.failWrite(stream); throw e; }
    }
    static byte[] derive(String password,byte[] salt) throws Exception {
        PBEKeySpec spec=new PBEKeySpec(password.toCharArray(),salt,600000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
    static Cipher cipher() throws Exception { return Cipher.getInstance("AES/GCM/NoPadding"); }
    void open(String password,byte[] backup) throws Exception {
        if(backup==null||backup.length<44)throw new IOException();
        decrypt(derive(password,Arrays.copyOf(backup,16)),backup);
    }
    static byte[] exportData(String password,byte[] plain)throws Exception{
        byte[] salt=new byte[16];random.nextBytes(salt);byte[] key=derive(password,salt);
        try{
            Cipher c=cipher();c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"));
            return join(join(salt,c.getIV()),c.doFinal(plain));
        }finally{Arrays.fill(key,(byte)0);Arrays.fill(plain,(byte)0);}
    }
    void decrypt(byte[] k,byte[] data) throws Exception {
        Cipher c=cipher();
        c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(k,"AES"),new GCMParameterSpec(128,data,16,12));
        JSONArray list=new JSONArray(new String(c.doFinal(data,28,data.length-28),"UTF-8"));
        for(int i=0;i<list.length();i++)
            for(String field:new String[]{"name","user","pass","pkg","sig"})
                list.getJSONObject(i).getString(field);
        for(int i=0;i<list.length();i++)list.getJSONObject(i).remove("history");
        snapshot=data; rows=list; key=k; salt=Arrays.copyOf(data,16);
    }
    synchronized void save(JSONArray list) throws Exception {
        Cipher c=cipher();
        c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"));
        byte[] data=join(join(salt,c.getIV()),c.doFinal(list.toString().getBytes("UTF-8")));
        if(data.length>4194304) throw new IOException();
        synchronized(Vault.class){
            if(file.getBaseFile().exists()&&!Arrays.equals(snapshot,file.readFully()))throw new IOException();
            write(file,data);snapshot=data;
        }
        rows=list;
    }
    Cipher biometric(boolean enroll) throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        Cipher c=cipher();
        if(enroll) {
            if(file.getBaseFile().exists())throw new IOException();
            KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(alias,3)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding")
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0,KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true).build());
            c.init(Cipher.ENCRYPT_MODE,g.generateKey());
        } else c.init(Cipher.DECRYPT_MODE,ks.getKey(alias,null),new GCMParameterSpec(128,bio.readFully(),0,12));
        return c;
    }
    void authenticated(Cipher c,boolean enroll) throws Exception {
        if(enroll){
            if(key==null){
                if(file.getBaseFile().exists())throw new IOException();
                key=new byte[32];random.nextBytes(key);salt=new byte[16];random.nextBytes(salt);rows=new JSONArray();
            }
            write(bio,join(c.getIV(),c.doFinal(key)));save(rows);
        }
        else {
            byte[] data=bio.readFully();
            decrypt(c.doFinal(data,12,data.length-12),file.readFully());
        }
    }
    void clear() {
        if(key!=null) Arrays.fill(key,(byte)0);
        key=null; rows=null;
    }
}
