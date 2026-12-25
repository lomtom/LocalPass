package pass.local;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public final class Demo extends Main {
    private static final String[][] samples={
        {"GitHub","alex@example.com","github.com","G"},
        {"Google","studio@example.com","accounts.google.com","G"},
        {"小米账号","138****0628","account.xiaomi.com","米"},
        {"Cloudflare","alex@example.com","dash.cloudflare.com","C"},
        {"Figma","design@example.com","figma.com","F"},
        {"Notion","studio@example.com","notion.so","N"},
        {"支付宝","186****1024","","支"},
        {"网易云音乐","林间微风","","音"},
        {"微信","green_forest","","微"},
        {"飞书","team@example.com","","飞"}
    };
    static final class Memory extends Vault {
        Memory(Context context){super(context);rows=new JSONArray();}
        @Override synchronized void save(JSONArray next){rows=next;}
    }
    @Override void protect(Window window){}
    @Override void onBackground(){}
    @Override void gate(){
        v=new Memory(this);
        try{
            for(int i=0;i<samples.length;i++){
                String[] a=samples[i];
                JSONObject row=new JSONObject().put("name",a[0]).put("user",a[1]).put("sites",a[2])
                    .put("pass","Demo-Only!"+(2026+i)).put("star",i<3).put("pkg","").put("sig","").put("sample",i);
                if(i==0||i==3||i==5)row.put("totp",sampleCode(i));
                v.rows.put(row);
            }
        }catch(Exception e){throw new IllegalStateException(e);}
        home();
    }
    JSONObject sampleCode(int n)throws JSONException{
        String[] seeds={"JBSWY3DPEHPK3PXP","MFRGGZDFMZTWQ2LK","GEZDGNBVGY3TQOJQ"};
        return new JSONObject().put("secret",seeds[n==0?0:n==3?1:2]).put("period",30)
            .put("digits",6).put("algorithm","SHA1").put("issuer","Demo").put("account","alex@example.com");
    }
    @Override void home(){showVault();}
    @Override void lock(){
        draft=null;sealed=null;pendingPhoto=null;
        super.lock();
    }
    @Override boolean previewBinding(Binding binding){
        try{binding.preview(sampleCode(0));}catch(Exception e){toast("无法显示示例");}
        return true;
    }
    @Override void copy(String value,long ttl){toast("演示模式 · 未写入剪贴板");}
    @Override void accountIcon(ImageView image,JSONObject row){
        int i=row.optInt("sample",-1);
        if(i<0||i>=samples.length){image.setImageResource(R.drawable.demo_logo);return;}
        int[] colors={0xff26282d,0xff4377d8,0xffff6900,0xffed852c,0xff7958c6,0xff32363b,0xff1689fa,0xffdf4255,0xff16ad65,0xff2873cd};
        Bitmap bitmap=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colors[i]);canvas.drawRoundRect(0,0,128,128,37,37,p);
        p.setColor(Color.WHITE);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(66);p.setTypeface(Typeface.DEFAULT_BOLD);
        canvas.drawText(samples[i][3],64,64-(p.ascent()+p.descent())/2,p);
        image.setImageBitmap(bitmap);
    }
    @Override void choose(String[] link,TextView pick,boolean web,List<String[]> links){
        String[] names=new String[samples.length];for(int i=0;i<names.length;i++)names[i]=samples[i][0];
        options("关联应用",names,i->{link[0]="demo."+i;pick.setText(names[i]);});
    }
    @Override String appName(String pkg,String fallback){
        for(int i=0;i<samples.length;i++)if(pkg.equals("demo."+i))return samples[i][0];
        return fallback;
    }
    @Override void settings(){
        page("设置",this::home);block("自动填充");
        row(-1,"系统自动填充","模拟体验",this::login);
        row(-1,"可信浏览器","1 个",()->options("演示浏览器",new String[]{"Chrome"},n->{}));
        block("数据");
        item("导出备份",()->toast("演示版不导出数据"));item("导入备份",()->toast("演示版不读取备份"));
        int count=0;for(int i=0;i<v.rows.length();i++)if(v.rows.optJSONObject(i).optBoolean("deleted"))count++;
        row(-1,"回收站",count==0?"":count+" 条",this::bin);
        TextView footer=label("LocalPass Demo  ·  仅供截图，请勿输入真实信息",13,muted,false);
        footer.setGravity(Gravity.CENTER);add(body,footer,24);
        secondary("重置示例数据",this::gate);
    }
    void login(){
        page("登录",this::settings);note("example.com  ·  模拟登录");
        TextView user=button("邮箱",white,muted,()->{}),pass=button("密码",white,muted,()->{});
        add(body,user,22);add(body,pass,10);
        primary("登录",()->toast("演示模式 · 不会提交"));
        Runnable open=()->{
            Sheet sheet=new Sheet();
            add(sheet.panel,label("选择账号",22,ink,true),4);
            add(sheet.panel,label("LocalPass  ·  example.com",14,muted,false),8);
            for(int i=0;i<2;i++){
                String email=samples[i][1];
                add(sheet.panel,button(email,white,green,()->{
                    user.setText(email);pass.setText("••••••••");sheet.dismiss();
                }),12);
            }
            add(sheet.panel,button("取消",paper,muted,sheet::dismiss),10);sheet.open(-2);
        };
        user.setOnClickListener(x->open.run());pass.setOnClickListener(x->open.run());open.run();
    }
}
