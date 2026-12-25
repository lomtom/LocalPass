package pass.local;

import android.app.*;
import android.app.assist.AssistStructure;
import android.app.assist.AssistStructure.ViewNode;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.service.autofill.*;
import android.view.autofill.*;
import android.widget.*;
import java.security.MessageDigest;
import java.util.*;

public class Fill extends AutofillService {
    static String signature(Context c,String pkg) throws Exception {
        SigningInfo info=c.getPackageManager().getPackageInfo(pkg,PackageManager.GET_SIGNING_CERTIFICATES).signingInfo;
        Signature[] signatures=info.getApkContentsSigners();
        if(signatures.length!=1)throw new SecurityException();
        return android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()),2);
    }
    static String host(String input){
        try{
            String s=input.trim().toLowerCase(Locale.ROOT);
            java.net.URI uri=new java.net.URI(s.contains("://")?s:"https://"+s);
            String h=uri.getHost();
            if(!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||uri.getPort()!=-1
                    ||h==null||!h.contains(".")||h.endsWith(".")||!h.equals(uri.getRawAuthority()))return "";
            return h;
        }catch(Exception e){return "";}
    }
    static boolean browser(Context c,String pkg){
        Intent i=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://example.org"))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg);
        for(ResolveInfo r:c.getPackageManager().queryIntentActivities(i,PackageManager.GET_RESOLVED_FILTER))
            if(r.filter!=null&&r.filter.countDataAuthorities()==0)return true;
        return false;
    }
    static Set<String> browsers(Context c){
        SharedPreferences p=c.getSharedPreferences("web",0);
        Set<String> set=new TreeSet<>(p.getStringSet("trusted",Collections.emptySet()));
        String old=p.getString("browser","");
        if(!old.isEmpty())set.add(old);
        return set;
    }
    static boolean trusted(Context c,String pkg,String sig){
        return browsers(c).contains(pkg+"|"+sig);
    }
    static class Fields {
        AutofillId user,password,guess;
        String domain="";
        int best,guesses;
        boolean skip,web,focused,register;
        Map<AutofillId,String> values=new HashMap<>();
        String value(AutofillId id){return values.getOrDefault(id,"");}
        void visit(ViewNode n,String origin){
            if(n.getWebDomain()!=null){
                web=true;
                String name=host(n.getWebDomain());
                if(!"https".equalsIgnoreCase(n.getWebScheme())||name.isEmpty()
                        ||!name.equalsIgnoreCase(n.getWebDomain())||(!domain.isEmpty()&&!domain.equals(name)))skip=true;
                origin=domain=name;
            }
            if("android.webkit.WebView".equals(n.getClassName())||n.getHtmlInfo()!=null)web=true;
            AutofillId id=n.getAutofillId();
            if(id!=null&&n.getAutofillType()==1&&n.getVisibility()==0&&n.isEnabled()){
                AutofillValue val=n.getAutofillValue();
                if(val!=null&&val.isText()&&val.getTextValue()!=null)values.put(id,val.getTextValue().toString());
                String hints=Arrays.toString(n.getAutofillHints());
                String meta=hints+" "+n.getHint()+" "+n.getIdEntry()+" "+n.getContentDescription();
                String type="";
                if(n.getHtmlInfo()!=null&&n.getHtmlInfo().getAttributes()!=null)
                    for(android.util.Pair<String,String> a:n.getHtmlInfo().getAttributes()){
                        if("type".equals(a.first))type=a.second;
                        if(Arrays.asList("name","id","type","autocomplete","aria-label","placeholder").contains(a.first))meta+=" "+a.second;
                    }
                meta=meta.toLowerCase(Locale.ROOT);
                int t=n.getInputType()&4095;
                boolean secret=t==129||t==145||t==225||"password".equalsIgnoreCase(type)
                    ||hints.toLowerCase(Locale.ROOT).contains("password")||meta.contains("current-password");
                boolean excluded=meta.matches("(?s).*(one.?time|otp|captcha|verification|sms.?code|verify.?code|security.?code|auth.?code|pin.?code|验证码|动态码|search|搜索|credit.card|cvv).*");
                if(meta.matches("(?s).*(new.?password|新密码|确认密码|confirm.?pass).*"))register=true;
                if(!excluded&&(!web||!origin.isEmpty())){
                    if(secret){
                        if(password!=null)skip=true;
                        password=id;
                    }else{
                        int score=meta.matches("(?s).*(username|user.name|账号|帐号|用户名).*")?5:
                            meta.matches("(?s).*(email|mail|phone|mobile|account|login|user|邮箱|手机|电话|登录名).*")?4:
                            (t==33||t==209||(t&15)==3||"tel".equals(type))?3:0;
                        if(n.isFocused()&&score>0)score+=3;
                        if(score>best){user=id;best=score;}
                        if(password==null&&((t&15)==1||t==0)&&(n.getInputType()&131072)==0){guess=id;guesses++;}
                    }
                    if(n.isFocused())focused=true;
                }
            }
            for(int i=0;i<n.getChildCount();i++)visit(n.getChildAt(i),origin);
        }
    }
    static RemoteViews view(Context c,String s){
        RemoteViews r=new RemoteViews(c.getPackageName(),R.layout.suggestion);
        r.setTextViewText(R.id.suggestion_text,s);return r;
    }
    public void onFillRequest(FillRequest request,CancellationSignal cancel,FillCallback callback){
        FillResponse response=null;
        try {
            List<FillContext> list=request.getFillContexts();
            AssistStructure structure=list.get(list.size()-1).getStructure();
            String pkg=structure.getActivityComponent().getPackageName();
            boolean browser=browser(this,pkg);
            Fields f=new Fields();
            for(int i=0;i<structure.getWindowNodeCount();i++){
                Fields candidate=new Fields();
                candidate.web=browser;
                candidate.visit(structure.getWindowNodeAt(i).getRootViewNode(),"");
                f=candidate;
                if(f.focused)break;
            }
            if(f.password!=null&&f.user==null&&f.guesses==1)f.user=f.guess;
            if(!f.skip&&(f.password!=null||f.user!=null)&&!pkg.equals(getPackageName())&&new Vault(this).file.getBaseFile().exists()){
                String sig=signature(this,pkg);
                if(f.web&&(!browser||f.domain.isEmpty()||!trusted(this,pkg,sig))){callback.onSuccess(null);return;}
                String target=f.web?f.domain:pkg;
                FillResponse.Builder builder=new FillResponse.Builder();
                boolean save=f.password!=null;
                if(save){
                    SaveInfo.Builder info=new SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD|SaveInfo.SAVE_DATA_TYPE_USERNAME,new AutofillId[]{f.password});
                    if(f.user!=null)info.setOptionalIds(new AutofillId[]{f.user});
                    Bundle state=new Bundle();
                    state.putString("pkg",pkg);state.putString("signature",sig);state.putString("domain",f.domain);
                    state.putParcelable("login",f.user);state.putParcelable("secret",f.password);
                    builder.setClientState(state).setSaveInfo(info.build());
                }
                if(!f.value(f.password).isEmpty())f.password=null;
                if(f.register&&f.password==null){callback.onSuccess(save?builder.build():null);return;}
                if(f.password==null&&(f.user==null||!f.value(f.user).isEmpty())){callback.onSuccess(save?builder.build():null);return;}
                Intent intent=new Intent(this,Unlock.class).putExtra("pkg",pkg).putExtra("sig",sig)
                    .putExtra("target",target).putExtra("domain",f.domain)
                    .putExtra("typed",f.value(f.user)).putExtra("register",f.register).putExtra("user",f.user).putExtra("pass",f.password);
                PendingIntent auth=PendingIntent.getActivity(this,Vault.random.nextInt(),intent,
                    PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_IMMUTABLE);
                String action=f.register?"生成密码":f.password==null?"填入账号":f.user==null?"填入密码":"填入账号和密码";
                Dataset.Builder locked=new Dataset.Builder(view(this,"LocalPass · "+action+(f.web?" · "+target:"")));
                if(f.user!=null)locked.setValue(f.user,null,(java.util.regex.Pattern)null,view(this,"LocalPass · "+action+(f.web?" · "+target:"")));
                if(f.password!=null)locked.setValue(f.password,null);
                response=builder.addDataset(locked.setAuthentication(auth.getIntentSender()).build()).build();
            }
        }catch(Exception ignored){}
        callback.onSuccess(response);
    }
    static String submitted(ViewNode node,AutofillId wanted){
        if(wanted==null)return "";
        if(wanted.equals(node.getAutofillId())){
            AutofillValue value=node.getAutofillValue();
            if(value!=null&&value.isText()&&value.getTextValue()!=null)return value.getTextValue().toString();
        }
        for(int i=0;i<node.getChildCount();i++){
            String found=submitted(node.getChildAt(i),wanted);
            if(!found.isEmpty())return found;
        }
        return "";
    }
    public void onSaveRequest(SaveRequest request,SaveCallback callback){
        String token=null;
        try{
            List<FillContext> contexts=request.getFillContexts();
            Bundle state=request.getClientState();
            String pkg=contexts.get(contexts.size()-1).getStructure().getActivityComponent().getPackageName();
            String sig=signature(this,pkg);
            if(pkg.equals(getPackageName())||(state!=null&&(!pkg.equals(state.getString("pkg"))||!sig.equals(state.getString("signature")))))throw new SecurityException();
            boolean browser=browser(this,pkg);
            String pass="",user="",site="";
            AutofillId secret=state==null?null:state.getParcelable("secret");
            AutofillId login=state==null?null:state.getParcelable("login");
            for(int j=contexts.size()-1;j>=0;j--){
                AssistStructure structure=contexts.get(j).getStructure();
                if(!pkg.equals(structure.getActivityComponent().getPackageName()))continue;
                for(int i=0;i<structure.getWindowNodeCount();i++){
                    ViewNode root=structure.getWindowNodeAt(i).getRootViewNode();
                    Fields f=new Fields();f.web=browser;f.visit(root,"");
                    if(f.skip||f.web&&(!browser||f.domain.isEmpty()||!trusted(this,pkg,sig)))continue;
                    if(state!=null&&!f.domain.equals(state.getString("domain")))continue;
                    if(!pass.isEmpty()&&!site.equals(f.domain))continue;
                    String candidate=submitted(root,secret==null?f.password:secret);
                    if(pass.isEmpty()&&!candidate.isEmpty()){pass=candidate;site=f.domain;}
                    if(login!=null&&user.isEmpty()&&(!pass.isEmpty()||state!=null))user=submitted(root,login);
                    if(login==null&&!candidate.isEmpty()&&user.isEmpty())
                        user=f.value(f.user!=null?f.user:f.guesses==1?f.guess:null);
                }
                if(!pass.isEmpty()&&(!user.isEmpty()||login==null))break;
            }
            if(pass.isEmpty()){callback.onFailure("登录页没有提供可保存的密码，请手动添加");return;}
            token=PendingSave.put(this,pkg,sig,site,user,pass);
            Intent intent=new Intent(this,Unlock.class).putExtra("save",token)
                .putExtra("target",site.isEmpty()?pkg:site).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            IntentSender sender=PendingIntent.getActivity(this,Vault.random.nextInt(),intent,
                PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_IMMUTABLE).getIntentSender();
            callback.onSuccess(sender);
        }catch(Exception e){
            if(token!=null)callback.onSuccess();
            else callback.onFailure("未能暂存登录信息，请检查来源或手动保存");
        }
    }
}
