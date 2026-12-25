package pass.local;

import android.net.Uri;
import java.io.*;
import java.time.*;
import java.util.*;
import org.json.*;
import javax.crypto.spec.SecretKeySpec;
import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

final class Otp {
    static byte[] decode(String text){
        String s=text.replaceAll("[\\s-]","").replaceFirst("=+$","").toUpperCase(Locale.ROOT);
        if(s.length()<16||s.length()>1024)throw new IllegalArgumentException();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        int bits=0,buffer=0;
        for(char ch:s.toCharArray()){
            int n="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(ch);
            if(n<0)throw new IllegalArgumentException();
            buffer=(buffer<<5)|n;bits+=5;
            if(bits>=8){bits-=8;out.write(buffer>>>bits);}
        }
        if(bits>=5||(buffer&((1<<bits)-1))!=0)throw new IllegalArgumentException();
        return out.toByteArray();
    }
    static String param(Uri uri,String name,String fallback){
        List<String> values=uri.getQueryParameters(name);
        if(values.size()>1)throw new IllegalArgumentException();
        return values.isEmpty()?fallback:values.get(0);
    }
    static JSONObject parse(String text,String algorithm,int digits,int period,boolean qr)throws Exception{
        String key=text.trim(),issuer="",user="";
        if(qr||key.startsWith("otpauth://")){
            Uri uri=Uri.parse(key);
            if(!"otpauth".equals(uri.getScheme())||!"totp".equals(uri.getAuthority()))throw new IllegalArgumentException();
            String[] parts=uri.getLastPathSegment().split(":",2);
            issuer=param(uri,"issuer",parts.length==2?parts[0]:"").trim();
            user=parts[parts.length-1].trim();
            key=param(uri,"secret","");
            algorithm=param(uri,"algorithm","SHA1").toUpperCase(Locale.ROOT).replace("-","");
            digits=Integer.parseInt(param(uri,"digits","6"));
            period=Integer.parseInt(param(uri,"period","30"));
        }
        JSONObject o=new JSONObject().put("secret",key).put("issuer",issuer).put("account",user)
            .put("algorithm",algorithm).put("digits",digits).put("period",period);
        code(o,System.currentTimeMillis());return o;
    }
    static String code(JSONObject o,long time)throws Exception{
        String alg=o.getString("algorithm");
        int digits=o.getInt("digits"),period=o.getInt("period");
        if(!alg.matches("SHA(1|256|512)")||(digits!=6&&digits!=8)||period<1||period>3600)throw new IllegalArgumentException();
        String mac="Hmac"+alg;byte[] key=decode(o.getString("secret"));
        try{
            TimeBasedOneTimePasswordGenerator g=new TimeBasedOneTimePasswordGenerator(Duration.ofSeconds(period),digits,mac);
            return g.generateOneTimePasswordString(new SecretKeySpec(key,mac),Instant.ofEpochMilli(time),Locale.US);
        }finally{Arrays.fill(key,(byte)0);}
    }
    static String read(LuminanceSource source)throws Exception{
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source)),
            Collections.singletonMap(DecodeHintType.TRY_HARDER,Boolean.TRUE)).getText();
    }
}
