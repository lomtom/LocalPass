package pass.local;

import android.content.*;
import android.service.autofill.*;
import android.view.autofill.*;
import android.widget.*;
import android.view.*;
import android.text.*;
import org.json.*;
import java.util.*;

public class Unlock extends Screen {
    String pkg,sig,domain,target,typed;
    boolean valid(){
        try{return Fill.signature(this,pkg).equals(sig)&&(domain.isEmpty()||Fill.trusted(this,pkg,sig));}
        catch(Exception e){return false;}
    }
    void home(){
        Intent i=getIntent();
        pkg=i.getStringExtra("pkg");sig=i.getStringExtra("sig");domain=i.getStringExtra("domain");
        target=i.getStringExtra("target");typed=i.getStringExtra("typed");
        if(i.hasExtra("save")){new PendingSave(this,i.getStringExtra("save")).start();return;}
        if(!valid()){finish();return;}

        if(i.getBooleanExtra("register",false)){generate();return;}
        ArrayList<JSONObject> matches=new ArrayList<>(),exact=new ArrayList<>();
        for(int j=0;j<v.rows.length();j++){
            JSONObject r=v.rows.optJSONObject(j);
            if(r.optString("pass").isEmpty()||!Records.linked(r,pkg,sig,domain))continue;
            String u=r.optString("user");
            if(u.equals(typed)&&!typed.isEmpty())exact.add(r);
            if(u.regionMatches(true,0,typed,0,typed.length()))matches.add(r);
        }
        if(!exact.isEmpty())matches=exact;
        if(matches.size()==1&&(typed.isEmpty()||!exact.isEmpty())){send(matches.get(0));return;}
        page(matches.isEmpty()?"没有匹配的账号":"选择账号",null);
        note(target);
        matches.sort((a,b)->a.optBoolean("star")==b.optBoolean("star")?Long.compare(b.optLong("used"),a.optLong("used")):Boolean.compare(b.optBoolean("star"),a.optBoolean("star")));
        for(JSONObject row:matches){
            TextView tile=button((row.optBoolean("star")?"★  ":"")+row.optString("name")+"   ·   "+row.optString("user"),white,green,()->send(row));
            try{android.graphics.drawable.Drawable icon=getPackageManager().getApplicationIcon(pkg);icon.setBounds(0,0,dp(30),dp(30));tile.setCompoundDrawables(icon,null,null,null);}catch(Exception ignored){}
            add(body,tile,10);
        }
        secondary("搜索并关联其他账号",this::search);
        secondary("取消",this::finish);
    }
    void search(){
        page("关联到 "+target,this::home);
        EditText text=field("输入账号或名称",false);
        LinearLayout results=box(false);add(body,results,10);
        text.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable e){
                results.removeAllViews();if(e.length()==0||v.rows==null)return;
                for(int j=0;j<v.rows.length();j++){
                    JSONObject row=v.rows.optJSONObject(j);String title=row.optString("name")+" · "+row.optString("user");
                    if(!row.optString("pass").isEmpty()&&!row.optBoolean("deleted")&&title.toLowerCase(Locale.ROOT).contains(e.toString().toLowerCase(Locale.ROOT)))
                        add(results,button(title,white,green,()->{
                            page("确认关联",Unlock.this::search);note("将 "+title+" 的登录信息交给以下目标，请核对身份。");note(target);
                            primary("信任并填充",()->{
                                try{
                                    if(!valid())throw new SecurityException();
                                    if(!Records.linked(row,pkg,sig,domain)){
                                        String key=domain.isEmpty()?"extra":"sites";
                                        row.put(key,(row.optString(key)+" "+(domain.isEmpty()?pkg+"|"+sig:domain)).trim());
                                        v.save(v.rows);
                                    }
                                    send(row);
                                }catch(Exception error){notice("关联失败","请重新解锁。");}
                            });secondary("取消",Unlock.this::finish);
                        }),8);
                }
            }
        });
    }
    void notice(String title,String text){
        page(title,null);note(text);secondary("关闭",this::finish);
    }
    void generate(){
        page("生成注册密码",null);note(target);
        String chars="ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%";
        StringBuilder s=new StringBuilder();
        for(int i=0;i<20;i++)s.append(chars.charAt(Vault.random.nextInt(chars.length())));
        note(s.toString());note("可先保存到本机。若注册失败，请在密码库中修改或删除此记录。");
        EditText account=field("注册账号",false);account.setText(typed);
        primary("保存新账号并填入密码",()->{
            String u=account.getText().toString().trim();
            if(u.isEmpty()){toast("请先填写账号");return;}
            try{
                if(!valid())throw new SecurityException();
                for(int j=0;j<v.rows.length();j++){
                    JSONObject r=v.rows.optJSONObject(j);
                    if(Records.linked(r,pkg,sig,domain)&&u.equals(r.optString("user"))){toast("账号已存在，请手动更新");return;}
                }
                JSONObject row=new JSONObject().put("name",target).put("user",u).put("pass",s.toString())
                    .put("pkg",domain.isEmpty()?pkg:"").put("sig",domain.isEmpty()?sig:"").put("sites",domain);
                v.rows.put(Records.update(new JSONObject(),row));v.save(v.rows);send(row);
            }catch(Exception e){notice("保存失败","请重新打开密码库。");}
        });
        secondary("仅填入，不保存",()->{try{send(new JSONObject().put("user",typed).put("pass",s.toString()));}catch(Exception e){finish();}});
        secondary("重新生成",this::generate);secondary("取消",this::finish);
    }
    void send(JSONObject row){
        try {
            if(!valid())throw new SecurityException();
            AutofillId user=getIntent().getParcelableExtra("user"),pass=getIntent().getParcelableExtra("pass");
            Dataset.Builder b=new Dataset.Builder(Fill.view(this,row.getString("user")));
            if(user!=null&&(pass==null||!row.getString("user").equals(typed))&&!getIntent().getBooleanExtra("register",false))
                b.setValue(user,AutofillValue.forText(row.getString("user")));
            if(pass!=null)b.setValue(pass,AutofillValue.forText(row.getString("pass")));
            setResult(RESULT_OK,new Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT,b.build()));
        }catch(Exception e){notice("填充失败","请重新打开登录页面，再选择账号。");return;}
        finish();
    }
}
