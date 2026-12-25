package pass.local;

import android.app.*;
import android.net.Uri;
import android.content.*;
import android.content.ClipboardManager;
import android.content.pm.*;
import android.graphics.Typeface;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.autofill.AutofillManager;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

public class Main extends Screen {
    class Code extends LinearLayout {
        final TextView number,seconds;
        final View ring;
        JSONObject config;
        long slot=-1;
        float fraction;
        int tint;
        Runnable tick=this::update;
        Code(boolean full){
            super(Main.this);setGravity(Gravity.CENTER);setBaselineAligned(false);setOrientation(HORIZONTAL);
            number=label("",full?25:16,green,true);number.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
            number.setSingleLine();number.setIncludeFontPadding(false);
            addView(number);seconds=label("",13,muted,false);
            if(full){flex(this,seconds);seconds.setGravity(Gravity.END);}
            ring=new View(Main.this){
                final android.graphics.Paint p=new android.graphics.Paint(1);
                protected void onDraw(android.graphics.Canvas c){
                    float d=dp(2);p.setStrokeWidth(dp(3));p.setStyle(android.graphics.Paint.Style.STROKE);
                    p.setColor(edge());c.drawArc(d,d,getWidth()-d,getHeight()-d,0,360,false,p);
                    p.setColor(tint);c.drawArc(d,d,getWidth()-d,getHeight()-d,-90,360*fraction,false,p);
                }
            };
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(21),dp(21));params.leftMargin=dp(7);addView(ring,params);
            setMinimumHeight(dp(48));press(this);
            setOnClickListener(x->{
                try{
                    long now=System.currentTimeMillis(),period=config.getLong("period")*1000L;
                    copy(Otp.code(config,now),period-now%period);
                }catch(Exception e){toast("验证码配置无效，请重新绑定");}
            });
        }
        void bind(JSONObject item){config=item;slot=-1;update();}
        protected void onAttachedToWindow(){super.onAttachedToWindow();post(tick);}
        protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
        void update(){
            removeCallbacks(tick);
            if(config==null||!isAttachedToWindow()||getVisibility()!=VISIBLE||v.rows==null)return;
            try{
                long now=System.currentTimeMillis(),period=config.getLong("period")*1000L,left=period-now%period;
                if(slot!=now/period){
                    String s=Otp.code(config,now);int mid=s.length()/2;
                    number.setText(s.substring(0,mid)+" "+s.substring(mid));slot=now/period;
                }
                tint=left<=5000?(dark?0xffffb568:0xffb54908):green;
                number.setTextColor(tint);seconds.setText((left+999)/1000+" 秒");
                fraction=(float)left/period;ring.invalidate();
                setContentDescription("复制动态验证码 "+number.getText()+"，剩余 "+seconds.getText());
                postDelayed(tick,1000-now%1000);
            }catch(Exception e){number.setText("需重绑");}
        }
    }
    void codeCard(LinearLayout parent,JSONObject config){
        LinearLayout card=box(false);card.setPadding(dp(16),dp(14),dp(16),dp(6));card.setBackground(shape(white,18));
        add(card,label("动态验证码  ·  点击复制",13,muted,false),0);
        Code code=new Code(true);add(card,code,0);code.bind(config);card.setOnClickListener(x->code.performClick());add(parent,card,12);
    }
    Uri pendingPhoto;
    boolean cameraRequested;
    Binding binding;
    boolean previewBinding(Binding binding){return false;}
    class Binding {
        final EditText name,user;
        final TextView control;
        Runnable save,removeOnly;
        JSONObject config;
        Binding(EditText name,EditText user,JSONObject old){
            this.name=name;this.user=user;config=old;
            control=button("",white,green,this::chooseMethod);render();add(body,control,12);
        }
        void render(){control.setText(config==null?"＋ 添加动态验证码":"动态验证码  ·  已绑定  ›");}
        void chooseMethod(){
            if(previewBinding(this))return;
            String[] labels=config==null?new String[]{"扫描二维码","从相册识别","手动输入密钥"}:
                new String[]{"扫码替换","从相册替换","手动替换密钥","移除动态验证码"};
            options("动态验证码",labels,n->{
                if(n==0){
                    if(checkSelfPermission(android.Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)scan();
                    else{cameraRequested=true;requestPermissions(new String[]{android.Manifest.permission.CAMERA},83);}
                }else if(n==1){
                    try{startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),84);}
                    catch(Exception e){toast("无法打开相册");}
                }else if(n==2)manual();
                else if(removeOnly!=null)removeOnly.run();
                else confirm("移除动态验证码？","请先确认有其他登录方式。保存账号后本机将不再生成此验证码。","移除",()->{config=null;render();});
            });
        }
        void scan(){
            Sheet sheet=new Sheet();add(sheet.panel,label("扫描两步验证二维码",20,ink,true),4);
            Scan preview=new Scan(Main.this,text->{sheet.dismiss();if(binding==this)accept(text);});
            sheet.panel.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
            add(sheet.panel,button("取消",paper,green,sheet::dismiss),10);
            sheet.setOnDismissListener(d->preview.close());
            sheet.open((int)(getWindowManager().getCurrentWindowMetrics().getBounds().height()*.72));
        }
        void photo(Uri uri){
            new Thread(()->{
                try{String raw=Scan.photo(getContentResolver(),uri);runOnUiThread(()->{if(binding==this&&active)accept(raw);});}
                catch(Exception e){runOnUiThread(()->{if(binding==this)toast("未识别到二维码，请选择清晰的原图");});}
            }).start();
        }
        void accept(String raw){
            if(raw==null){toast("无法打开相机，请使用相册或手动输入");return;}
            try{preview(Otp.parse(raw,"SHA1",6,30,true));}
            catch(Exception e){toast("请使用单个账号的 TOTP 设置二维码");}
        }
        void manual(){
            Sheet sheet=new Sheet();LinearLayout panel=sheet.panel;
            add(panel,label("输入设置密钥",21,ink,true),2);
            EditText key=new Entry("Base32 密钥或 otpauth 链接",true);add(panel,key,14);
            LinearLayout advanced=box(false);
            TextView alg=button("SHA1",white,green,()->{}),digits=button("6 位",white,green,()->{});
            alg.setOnClickListener(x->alg.setText(alg.getText().toString().equals("SHA1")?"SHA256":alg.getText().toString().equals("SHA256")?"SHA512":"SHA1"));
            digits.setOnClickListener(x->digits.setText(digits.getText().toString().equals("6 位")?"8 位":"6 位"));
            EditText period=new Entry("周期（秒）",false);period.setInputType(InputType.TYPE_CLASS_NUMBER);period.setText("30");
            LinearLayout line=box(true);flex(line,alg);flex(line,digits);flex(line,period);add(advanced,line,4);
            add(panel,button("高级设置  ·  算法 / 位数 / 秒数",paper,muted,()->advanced.setVisibility(advanced.getVisibility()==View.GONE?View.VISIBLE:View.GONE)),4);
            add(panel,advanced,0);advanced.setVisibility(View.GONE);
            TextView error=label("",14,muted,false);add(panel,error,4);
            add(panel,button("预览验证码",green,white,()->{
                try{
                    JSONObject candidate=Otp.parse(key.getText().toString(),alg.getText().toString(),digits.getText().charAt(0)-48,Integer.parseInt(period.getText().toString()),false);
                    key.setText("");sheet.dismiss();preview(candidate);
                }catch(Exception e){error.setText("请检查密钥、位数及周期。密钥至少 16 个 Base32 字符。");}
            }),8);sheet.open(-2);
        }
        void preview(JSONObject next){
            Sheet sheet=new Sheet();LinearLayout panel=sheet.panel;
            add(panel,label(config==null?"确认绑定":"确认替换",21,ink,true),4);
            TextView who=label((next.optString("issuer")+"  "+next.optString("account")).trim(),15,ink,true);
            who.setMaxLines(2);add(panel,who,8);codeCard(panel,next);
            add(panel,label("确认后保存当前记录，无需填写密码。请核对账号并完成网站验证。",14,muted,false),10);
            add(panel,button(config==null?"绑定并保存":"替换并保存",green,white,()->{
                config=next;
                if(user.length()==0)user.setText(next.optString("account"));render();sheet.dismiss();save.run();
            }),12);add(panel,button("取消",paper,green,sheet::dismiss),2);sheet.open(-2);
        }
    }
    public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request!=83)return;
        cameraRequested=grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED;
        if(!cameraRequested)toast("相机未授权，仍可使用相册或手动输入");
        else if(binding!=null){cameraRequested=false;binding.scan();}
    }
    class Feed extends ScrollView{
        FrameLayout canvas;
        BaseAdapter source;
        View empty;
        int step=Math.max(dp(84),Math.round(76*getResources().getDisplayMetrics().scaledDensity));
        int first=-1;
        final ArrayDeque<View> recycled=new ArrayDeque<>();
        AdapterView.OnItemClickListener tap;
        AdapterView.OnItemLongClickListener hold;
        android.database.DataSetObserver watcher=new android.database.DataSetObserver(){public void onChanged(){reload();}};
        Feed(){
            super(Main.this);canvas=new FrameLayout(Main.this);addView(canvas,-1,-2);
            setVerticalScrollBarEnabled(false);setOverScrollMode(OVER_SCROLL_NEVER);
            setOnScrollChangeListener((v,x,y,oldX,oldY)->{if(y/step!=oldY/step)postOnAnimation(this::drawRows);});
        }
        void setEmptyView(View e){empty=e;}
        void setOnItemClickListener(AdapterView.OnItemClickListener l){tap=l;}
        void setOnItemLongClickListener(AdapterView.OnItemLongClickListener l){hold=l;}
        BaseAdapter getAdapter(){return source;}
        int getFirstVisiblePosition(){return getScrollY()/step;}
        void setSelection(int pos){post(()->{scrollTo(0,pos*step);drawRows();});}
        void setAdapter(BaseAdapter a){
            if(source!=null)source.unregisterDataSetObserver(watcher);
            source=a;recycled.clear();if(a!=null)a.registerDataSetObserver(watcher);reload();
        }
        void reload(){
            int count=source==null?0:source.getCount();
            setVisibility(count==0?GONE:VISIBLE);if(empty!=null)empty.setVisibility(count==0?VISIBLE:GONE);
            canvas.setMinimumHeight(count*step);canvas.requestLayout();
            first=-1;canvas.removeAllViews();post(this::drawRows);
        }
        protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);first=-1;post(this::drawRows);}
        void drawRows(){
            if(source==null||getHeight()==0||!isAttachedToWindow())return;
            int start=Math.max(0,getFirstVisiblePosition()-2);
            if(start==first)return;first=start;
            int end=Math.min(source.getCount(),start+getHeight()/step+6);
            for(int j=canvas.getChildCount()-1;j>=0;j--){
                View child=canvas.getChildAt(j);int idx=(Integer)child.getTag();
                if(idx<start||idx>=end){canvas.removeViewAt(j);if(hold!=null)recycled.offer(child);}
            }
            for(int j=start;j<end;j++){
                if(canvas.findViewWithTag(Integer.valueOf(j))!=null)continue;
                int idx=j;View row=source.getView(idx,recycled.poll(),canvas);
                row.animate().cancel();row.setAlpha(1);row.setScaleX(1);row.setScaleY(1);
                row.setTag(idx);press(row);
                row.setOnClickListener(v->{if(tap!=null)tap.onItemClick(null,v,idx,idx);});
                if(hold!=null)row.setOnLongClickListener(v->hold.onItemLongClick(null,v,idx,idx));
                FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,step-dp(7));p.topMargin=idx*step;canvas.addView(row,p);
            }
        }
    }
    class Sheet extends Dialog{
        LinearLayout panel;
        Sheet(){
            super(Main.this,android.R.style.Theme_Material_Light_Dialog_NoActionBar);
            Window w=getWindow();protect(w);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(.36f);w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setGravity(Gravity.BOTTOM);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            panel=box(false);panel.setBackground(shape(paper,26));panel.setPadding(dp(18),dp(12),dp(18),dp(22));
            panel.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            View handle=new View(Main.this);handle.setBackground(shape(subdued(),2));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(38),dp(4));p.gravity=Gravity.CENTER_HORIZONTAL;p.bottomMargin=dp(14);panel.addView(handle,p);
            setContentView(panel);setCanceledOnTouchOutside(true);
        }
        void open(int height){
            dialog=this;show();getWindow().setLayout(-1,height);
            panel.setTranslationY(dp(35));panel.setAlpha(.4f);
            panel.animate().translationY(0).alpha(1).setDuration(190).start();
        }
    }
    void options(String title,String[] values,java.util.function.IntConsumer select){menu(title,values,-1,select);}
    void menu(String title,String[] values,int selected,java.util.function.IntConsumer select){
        Sheet sheet=new Sheet();LinearLayout panel=sheet.panel;
        add(panel,label(title,21,ink,true),3);
        ScrollView viewport=new ScrollView(this);LinearLayout choices=box(false);viewport.addView(choices);
        for(int i=0;i<values.length;i++){
            int n=i;boolean chosen=i==selected;
            LinearLayout row=box(true);row.setBackground(shape(chosen?mint:white,15));row.setPadding(dp(16),dp(15),dp(16),dp(15));
            flex(row,label(values[i],16,chosen?green:ink,chosen));
            if(chosen)row.addView(new Mark(6,green),dp(21),dp(21));
            press(row);row.setOnClickListener(v->{sheet.dismiss();select.accept(n);});add(choices,row,7);
        }
        panel.addView(viewport,new LinearLayout.LayoutParams(-1,-2,1));
        add(panel,button("取消",paper,muted,sheet::dismiss),8);sheet.open(-2);
    }
    void confirm(String title,String message,String ok,Runnable action){
        Sheet sheet=new Sheet();LinearLayout panel=sheet.panel;
        add(panel,label(title,22,ink,true),6);
        ScrollView view=new ScrollView(this);TextView desc=label(message,16,muted,false);desc.setPadding(0,dp(14),0,dp(22));view.addView(desc);
        panel.addView(view,new LinearLayout.LayoutParams(-1,-2,1));
        LinearLayout controls=box(true);add(panel,controls,4);
        flex(controls,button("取消",white,muted,sheet::dismiss));controls.addView(new View(this),dp(10),1);
        boolean danger=ok.matches(".*(删除|移入|覆盖|关闭).*");
        flex(controls,button(ok,danger?0xffae3838:green,danger?0xffffffff:white,()->{sheet.dismiss();action.run();}));
        sheet.open(-2);
    }
    String query="";
    int position;
    Runnable draft;
    EditText finder;
    ArrayList<Integer> indices=new ArrayList<>();
    Feed entries;
    String date(long t){return t==0?"暂无记录":new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA).format(new Date(t));}
    void home(){
        String token=PendingSave.next(this);
        if(token!=null&&sealed==null&&draft==null){new PendingSave(this,token).start();return;}
        showVault();
    }
    void accountIcon(ImageView icon,JSONObject r){
        try{icon.setImageDrawable(getPackageManager().getApplicationIcon(r.getString("pkg")));}catch(Exception e){icon.setImageResource(R.drawable.logo);}
    }
    void showVault(){
        if(returning){returning=false;settings();return;}
        draft=null;
        page("密码库",null);
        body.removeAllViews();
        LinearLayout header=box(true);add(body,header,6);
        flex(header,label("密码库",29,ink,true));
        String pendingId=PendingSave.next(this);
        if(pendingId!=null)header.addView(button("待保存",mint,green,()->new PendingSave(this,pendingId).start()));
        FrameLayout gear=new FrameLayout(this);gear.setContentDescription("设置");gear.setBackground(shape(mint,17));
        gear.addView(new Mark(2,green),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));press(gear);
        gear.setOnClickListener(x->settings());header.addView(gear,dp(48),dp(48));
        LinearLayout search=box(true);add(body,search,12);
        finder=field("搜索名称、账号或网站",false);finder.setText(query);body.removeView(finder);flex(search,finder);
        TextView clear=button("清空",paper,green,()->finder.setText(""));search.addView(clear);
        clear.setVisibility(query.isEmpty()?View.GONE:View.VISIBLE);
        body.setPadding(dp(18),dp(6),dp(18),dp(8));
        scroll.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
        FrameLayout stage=new FrameLayout(this);
        root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        entries=new Feed();entries.setPadding(dp(18),0,dp(18),dp(94));entries.setClipToPadding(false);
        stage.addView(entries,-1,-1);
        TextView empty=label("",16,muted,false);empty.setGravity(Gravity.CENTER);stage.addView(empty,-1,-1);entries.setEmptyView(empty);
        TextView create=button("＋",green,white,()->edit(-1,null));create.setTextSize(28);create.setPadding(0,0,0,0);
        create.setIncludeFontPadding(false);create.setContentDescription("添加账号");create.setElevation(dp(5));create.setBackground(shape(green,21));
        FrameLayout.LayoutParams plus=new FrameLayout.LayoutParams(dp(60),dp(60),Gravity.BOTTOM|Gravity.END);
        plus.setMargins(0,0,dp(22),dp(22));stage.addView(create,plus);
        entries.setAdapter(new BaseAdapter(){
            public int getCount(){return indices.size();}
            public JSONObject getItem(int i){return v.rows.optJSONObject(indices.get(i));}
            public long getItemId(int i){return indices.get(i);}
            public View getView(int i,View recycled,ViewGroup parent){
                LinearLayout row=(LinearLayout)recycled;
                if(row==null){
                    row=box(true);row.setBackground(shape(white,16));row.setPadding(dp(14),dp(14),dp(14),dp(14));
                    row.addView(new ImageView(Main.this),dp(42),dp(42));
                    LinearLayout info=box(false);info.setPadding(dp(14),0,dp(6),0);flex(row,info);
                    add(info,label("",17,ink,true),0);add(info,label("",14,muted,false),3);
                    row.addView(button("",white,green,()->{}),dp(48),dp(48));row.addView(new Code(false),-2,-2);
                }
                JSONObject r=getItem(i);
                ImageView icon=(ImageView)row.getChildAt(0);
                accountIcon(icon,r);
                LinearLayout info=(LinearLayout)row.getChildAt(1);
                String u=r.optString("user");if(u.isEmpty())u="动态验证码";
                for(int j=0;j<2;j++){
                    TextView t=(TextView)info.getChildAt(j);t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
                    String shown=j==0?r.optString("name"):u;
                    int start=query.trim().isEmpty()?-1:shown.toLowerCase(Locale.ROOT).indexOf(query.trim().toLowerCase(Locale.ROOT));
                    SpannableString highlight=new SpannableString(shown);
                    if(start>=0&&start+query.trim().length()<=shown.length())highlight.setSpan(new android.text.style.BackgroundColorSpan(mint),start,start+query.trim().length(),33);
                    t.setText(highlight);
                }
                TextView star=(TextView)row.getChildAt(2);star.setBackgroundColor(white);star.setPadding(0,0,0,0);star.setTextSize(23);
                star.setText(r.optBoolean("star")?"★":"☆");star.setContentDescription(r.optBoolean("star")?"取消收藏":"加入收藏");
                Code code=(Code)row.getChildAt(3);JSONObject config=r.optJSONObject("totp");
                star.setVisibility(config==null?View.VISIBLE:View.GONE);code.setVisibility(config==null?View.GONE:View.VISIBLE);
                code.bind(config);
                int index=indices.get(i);star.setOnClickListener(x->favorite(index,star));return row;
            }
        });
        entries.setOnItemClickListener((p,x,i,id)->{position=entries.getFirstVisiblePosition();detail(indices.get(i));});
        entries.setOnItemLongClickListener((p,x,i,id)->{
            int index=indices.get(i);JSONObject r=v.rows.optJSONObject(index);
            List<String> labels=new ArrayList<>();
            List<Runnable> actions=new ArrayList<>();
            labels.add("移入回收站");actions.add(()->confirm("移入回收站？","可在设置中恢复此账号。","移入",()->trash(index,true,false)));
            labels.add(r.optBoolean("star")?"取消收藏":"加入收藏");actions.add(()->favorite(index,new TextView(this)));
            options(r.optString("name"),labels.toArray(new String[0]),n->actions.get(n).run());return true;
        });
        watch(finder,()->{query=finder.getText().toString();clear.setVisibility(query.isEmpty()?View.GONE:View.VISIBLE);position=0;refresh();});refresh();
        resumeDraft();
    }
    void watch(EditText e,Runnable action){watchText(e,action);}
    void watchText(TextView e,Runnable action){
        e.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){action.run();}
        });
    }
    void refresh(){
        indices.clear();
        for(int i=0;i<v.rows.length();i++){
            JSONObject r=v.rows.optJSONObject(i);
            if(r.optBoolean("deleted"))continue;
            if((r.optString("name")+" "+r.optString("user")+" "+r.optString("sites")).toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT)))indices.add(i);
        }
        java.text.Collator order=java.text.Collator.getInstance(Locale.CHINA);
        indices.sort((a,b)->{
            JSONObject x=v.rows.optJSONObject(a),y=v.rows.optJSONObject(b);
            int star=Boolean.compare(y.optBoolean("star"),x.optBoolean("star"));
            return star!=0?star:order.compare(x.optString("name"),y.optString("name"));
        });
        ((TextView)entries.empty).setText(query.trim().isEmpty()?"点击右下角 ＋ 添加第一个账号":"没有找到匹配的账号");
        ((BaseAdapter)entries.getAdapter()).notifyDataSetChanged();entries.setSelection(position);
    }
    Runnable hidePassword;
    void conceal(){
        if(hidePassword!=null){timer.removeCallbacks(hidePassword);hidePassword.run();hidePassword=null;}
    }
    protected void onPause(){conceal();super.onPause();}
    void page(String title,Runnable prev){binding=null;conceal();super.page(title,prev);}
    void paintStar(TextView star,boolean selected){
        star.setSelected(selected);star.setText(selected?"★":"☆");
        star.setContentDescription(selected?"取消收藏":"加入收藏");
    }
    TextView titleStar(boolean selected,int index){
        TextView heading=(TextView)body.getChildAt(0);
        body.removeView(heading);
        LinearLayout bar=box(true);add(body,bar,4);flex(bar,heading);
        heading.setMaxLines(2);heading.setEllipsize(TextUtils.TruncateAt.END);
        TextView star=button("",paper,green,()->{});
        star.setPadding(0,0,0,0);star.setTextSize(25);paintStar(star,selected);
        star.setOnClickListener(x->{
            if(index>=0)favorite(index,star);else paintStar(star,!star.isSelected());
        });
        bar.addView(star,dp(48),dp(48));return star;
    }
    void favorite(int i,TextView star){
        try{
            JSONObject row=v.rows.getJSONObject(i);boolean on=!row.optBoolean("star");
            JSONArray next=new JSONArray(v.rows.toString());next.getJSONObject(i).put("star",on);v.save(next);
            paintStar(star,on);
            if(entries!=null&&entries.isAttachedToWindow()){position=on?0:entries.getFirstVisiblePosition();refresh();}
        }catch(Exception e){toast("收藏失败，请重新解锁后重试");}
    }
    void credential(String title,String value,boolean secret){
        LinearLayout row=box(true);
        LinearLayout text=box(false);flex(row,text);
        text.setPadding(dp(16),dp(15),dp(10),dp(15));
        add(text,label(title,13,muted,false),0);
        TextView content=label(secret?"••••••••":value,17,ink,true);
        content.setTextDirection(View.TEXT_DIRECTION_LTR);
        add(text,content,5);
        text.setContentDescription(secret?"点击复制密码":"账号 "+value+"，点击复制");
        press(text);text.setOnClickListener(x->copy(value));
        if(secret){
            FrameLayout eye=new FrameLayout(this);
            Mark icon=new Mark(8,green);
            eye.addView(icon,new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));
            eye.setContentDescription("显示密码");press(eye);
            eye.setOnClickListener(x->{
                if(hidePassword!=null){conceal();return;}
                content.setText(value);icon.kind=9;icon.invalidate();eye.setContentDescription("隐藏密码");
                hidePassword=()->{
                    content.setText("••••••••");icon.kind=8;icon.invalidate();
                    eye.setContentDescription("显示密码");hidePassword=null;
                };
                timer.postDelayed(hidePassword,10000);
            });
            row.addView(eye,dp(56),dp(56));
        }
        line(row);
    }
    void detail(int index){
        JSONObject r=v.rows.optJSONObject(index);page(r.optString("name"),this::home);titleStar(r.optBoolean("star"),index);
        if(!r.optString("user").isEmpty()||!r.optString("pass").isEmpty())block("");
        if(!r.optString("user").isEmpty())credential("账号",r.optString("user"),false);
        if(!r.optString("pass").isEmpty())credential("密码",r.optString("pass"),true);
        if(r.optJSONObject("totp")!=null)codeCard(body,r.optJSONObject("totp"));
        primary("编辑账号",()->edit(index,null));
        ArrayList<String> apps=new ArrayList<>();
        if(!r.optString("pkg").isEmpty())apps.add(appName(r.optString("pkg"),""));
        for(String entry:r.optString("extra").split(" ")){
            int at=entry.indexOf('|');if(at>0)apps.add(appName(entry.substring(0,at),""));
        }
        if(!apps.isEmpty())note("应用    "+TextUtils.join("、",apps));
        if(!r.optString("sites").isEmpty())note("网站    "+r.optString("sites"));
    }
    byte[] sealed;
    JSONObject restored;
    void seal(JSONObject data){
        try{
            javax.crypto.Cipher c=Vault.cipher();
            c.init(1,new javax.crypto.spec.SecretKeySpec(v.key,"AES"));
            sealed=Vault.join(c.getIV(),c.doFinal(data.toString().getBytes("UTF-8")));
        }catch(Exception e){sealed=null;}
    }
    void resumeDraft(){
        if(sealed==null)return;
        try{
            javax.crypto.Cipher c=Vault.cipher();
            c.init(2,new javax.crypto.spec.SecretKeySpec(v.key,"AES"),new javax.crypto.spec.GCMParameterSpec(128,sealed,0,12));
            JSONObject data=new JSONObject(new String(c.doFinal(sealed,12,sealed.length-12),"UTF-8"));
            int idx=data.optInt("index",-1);
            if(idx>=0&&(idx>=v.rows.length()||v.rows.optJSONObject(idx).optBoolean("deleted")||!Records.identity(v.rows.optJSONObject(idx)).equals(data.optString("original"))))idx=-1;
            restored=data;edit(idx,null);toast("已恢复本次编辑");
        }catch(Exception ignored){}finally{sealed=null;restored=null;}
    }
    static final long LOCK_DELAY_MS=30000L;
    long lockAt;
    final Runnable expire=()->{if(!active&&lockAt!=0)lock();};
    final BroadcastReceiver screenOff=new BroadcastReceiver(){
        public void onReceive(Context context,Intent intent){
            if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())&&(v.rows!=null||busy||incoming!=null))lock();
        }
    };
    protected void onCreate(Bundle state){
        super.onCreate(state);
        registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }
    boolean deviceLocked(){
        return !getSystemService(PowerManager.class).isInteractive()||getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    void onBackground(){
        if(v.rows==null||busy||signal!=null||incoming!=null||isFinishing()||isChangingConfigurations()||deviceLocked()){
            lock();return;
        }
        timer.removeCallbacks(expire);
        lockAt=SystemClock.elapsedRealtime()+LOCK_DELAY_MS;
        timer.postDelayed(expire,LOCK_DELAY_MS);
    }
    protected void onStart(){
        super.onStart();
        timer.removeCallbacks(expire);
        long deadline=lockAt;lockAt=0;
        if(deadline==0||v.rows==null)return;
        if(SystemClock.elapsedRealtime()>=deadline||deviceLocked()){lock();return;}
        try{
            byte[] latest=v.file.readFully();
            if(!Arrays.equals(latest,v.snapshot)){
                if(draft!=null){lock();return;}
                v.decrypt(v.key,latest);home();
            }else if(draft==null&&PendingSave.next(this)!=null)home();
        }catch(Exception e){lock();}
    }
    protected void onDestroy(){
        timer.removeCallbacks(expire);unregisterReceiver(screenOff);
        if(v!=null)v.clear();
        super.onDestroy();
    }
    void lock(){
        timer.removeCallbacks(expire);lockAt=0;
        if(entries!=null)entries.setAdapter(null);
        if(draft!=null&&v.rows!=null)draft.run();
        group=null;draft=null;query="";position=0;entries=null;finder=null;indices.clear();
        if(incoming!=null)incoming.clear();incoming=null;
        super.lock();dialog=null;binding=null;
    }
    Vault incoming;
    void preview(Vault next){
        incoming=next;page("预览备份",()->lock());
        note("共 "+next.rows.length()+" 条记录，含回收站。");
        for(int i=0;i<Math.min(5,next.rows.length());i++)note(next.rows.optJSONObject(i).optString("name"));
        primary("比较记录",()->{
            Map<String,Integer> map=new HashMap<>();
            for(int i=0;i<v.rows.length();i++){
                JSONObject row=v.rows.optJSONObject(i);
                if(!row.optString("id").isEmpty())map.put("id:"+row.optString("id"),i);
                String key=Records.identity(row);
                map.put(key,map.containsKey(key)?-1:i);
            }
            int conflicts=0;
            for(int i=0;i<next.rows.length();i++)if(match(map,next.rows.optJSONObject(i))!=null)conflicts++;
            page("合并备份",this::lock);note("新增 "+(next.rows.length()-conflicts)+" 条，重合 "+conflicts+" 条。本机密码优先，重合账号仅补充缺少的动态验证码。");
            primary("确认合并",()->merge(map));
        });
    }
    Integer match(Map<String,Integer> map,JSONObject row){
        Integer idx=map.get("id:"+row.optString("id"));
        if(idx!=null)return idx;
        idx=map.get(Records.identity(row));
        if(idx==null||idx<0)return null;
        return row.has("id")&&v.rows.optJSONObject(idx).has("id")?null:idx;
    }
    void merge(Map<String,Integer> map){
        try{
            JSONArray a=new JSONArray(v.rows.toString());
            for(int i=0;i<incoming.rows.length();i++){
                JSONObject r=incoming.rows.getJSONObject(i);Integer j=match(map,r);
                if(j==null)a.put(r);
                else if(!r.optBoolean("deleted")&&!a.getJSONObject(j).optBoolean("deleted")&&r.optJSONObject("totp")!=null&&!a.getJSONObject(j).has("totp"))
                    a.getJSONObject(j).put("totp",r.getJSONObject("totp"));
            }
            v.save(a);incoming.clear();incoming=null;home();toast("合并完成");
        }catch(Exception e){toast("合并失败，请重新解锁");}
    }
    byte[] exportBytes;
    void exportBackup(){
        page("导出加密备份",this::settings);note("此口令只用于恢复备份，日常解锁无需输入。请单独保管。");
        EditText pass=field("备份口令 · 至少 12 位",true),again=field("再次输入",true);
        primary("选择保存位置",()->{
            if(busy)return;
            String password=pass.getText().toString();
            if(password.length()<12||!password.equals(again.getText().toString())){toast("请检查长度及两次输入是否一致");return;}
            int token=epoch;busy=true;byte[] plain=v.rows.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            pass.setText("");again.setText("");
            new Thread(()->{
                try{
                    byte[] data=Vault.exportData(password,plain);
                    runOnUiThread(()->{if(token==epoch&&active){busy=false;exportBytes=data;settings();picker(1);}});
                }catch(Exception e){runOnUiThread(()->{if(token==epoch){busy=false;toast("导出失败");}});}
            }).start();
        });
    }
    void bin(){
        page("回收站",this::settings);int count=0;
        for(int i=0;i<v.rows.length();i++){
            JSONObject r=v.rows.optJSONObject(i);int j=i;
            if(!r.optBoolean("deleted"))continue;count++;
            secondary(r.optString("name")+"  ·  "+r.optString("user"),()->options("选择操作",new String[]{"恢复","永久删除"},n->{
                if(n==0)trash(j,false,false);else confirm("永久删除？","此操作无法撤销","删除",()->trash(j,true,true));
            }));
        }
        if(count==0)note("回收站为空");
        else{
            int total=count;
            add(body,button("删除全部",white,dark?0xffff9389:0xffaa3333,()->confirm("永久删除全部 "+total+" 条记录？","只清空回收站，删除后无法撤销。","全部删除",()->{
                try{
                    JSONArray kept=new JSONArray();
                    for(int i=0;i<v.rows.length();i++)if(!v.rows.getJSONObject(i).optBoolean("deleted"))kept.put(v.rows.getJSONObject(i));
                    v.save(kept);bin();toast("回收站已清空");
                }catch(Exception e){toast("删除失败，请重新解锁");}
            })),18);
        }
    }
    void trash(int i,boolean deleted,boolean permanent){
        try{
            JSONArray a=new JSONArray(v.rows.toString());
            if(permanent)a.remove(i);else a.getJSONObject(i).put("deleted",deleted);
            v.save(a);draft=null;if(deleted&&!permanent)home();else bin();
        }catch(Exception e){toast("写入失败，请重新解锁");}
    }
    void edit(int index,String generated){
        JSONObject r=index<0?new JSONObject():v.rows.optJSONObject(index);
        JSONObject original=r;
        if(restored!=null)r=restored;
        page(index<0?"添加账号":"编辑账号",()->{draft=null;if(index<0)home();else detail(index);});
        TextView star=titleStar(r.optBoolean("star"),-1);
        note("名称");
        LinearLayout naming=box(true);add(body,naming,8);
        EditText name=new Entry("输入名称或选择应用",false);name.setText(r.optString("name"));
        flex(naming,name);naming.addView(new View(this),dp(8),1);
        String[] link={r.optString("pkg"),r.optString("sig")};
        ArrayList<String[]> links=new ArrayList<>();
        for(String part:r.optString("extra").split(" ")){int pos=part.indexOf('|');if(pos>0)links.add(new String[]{part.substring(0,pos),part.substring(pos+1)});}
        TextView pick=button(linkLabel(link,links),mint,green,()->{});
        pick.setSingleLine();pick.setEllipsize(TextUtils.TruncateAt.END);pick.setMaxWidth(dp(112));
        pick.setMinHeight(dp(54));pick.setContentDescription("选择关联应用，"+pick.getText());
        watchText(pick,()->{
            pick.setContentDescription("选择关联应用，"+pick.getText());
            if(name.getText().toString().trim().isEmpty()&&!link[0].isEmpty()){
                name.setText(appName(link[0],""));name.setSelection(name.length());
            }
        });
        pick.setOnClickListener(x->choose(link,pick,false,links));naming.addView(pick,-2,-2);
        note("登录账号");EditText user=field("用户名、手机或邮箱",false);user.setText(r.optString("user"));
        note("密码");
        FrameLayout frame=new FrameLayout(this);add(body,frame,10);
        EditText pwd=new Entry("可留空",true);pwd.setPadding(dp(16),dp(14),dp(100),dp(14));
        pwd.setText(generated==null?r.optString("pass"):generated);frame.addView(pwd,-1,-2);
        LinearLayout icons=box(true);frame.addView(icons,new FrameLayout.LayoutParams(-2,-2,Gravity.END|Gravity.CENTER_VERTICAL));
        Mark show=new Mark(8,green),roll=new Mark(7,green);
        for(Mark icon:new Mark[]{show,roll}){
            FrameLayout hit=new FrameLayout(this);hit.addView(icon,new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));
            hit.setContentDescription(icon==show?"显示密码":"生成密码");icons.addView(hit,dp(48),dp(48));press(hit);
        }
        View eye=icons.getChildAt(0);
        eye.setOnClickListener(x->{
            if(hidePassword!=null){conceal();return;}
            if(pwd.length()==0)return;
            hidePassword=()->{pwd.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());show.kind=8;show.invalidate();eye.setContentDescription("显示密码");hidePassword=null;};
            timer.postDelayed(hidePassword,10000);pwd.setTransformationMethod(null);
            show.kind=9;show.invalidate();eye.setContentDescription("隐藏密码");pwd.setSelection(pwd.length());
        });
        watch(pwd,()->{if(pwd.length()==0)conceal();});
        icons.getChildAt(1).setOnClickListener(x->{conceal();generator(pwd);});
        Binding token=new Binding(name,user,r.optJSONObject("totp"));binding=token;
        if(index>=0&&original.optString("pass").isEmpty())token.removeOnly=()->{
            if(pwd.length()==0&&user.getText().toString().trim().isEmpty())confirm("将验证码移入回收站？","这条记录没有密码，移除后可在回收站恢复。","移入",()->trash(index,true,false));
            else confirm("移除动态验证码？","保存后将保留登录账号，不再生成动态验证码。","移除",()->{token.config=null;token.render();});
        };
        if(pendingPhoto!=null){Uri uri=pendingPhoto;pendingPhoto=null;token.photo(uri);}
        if(cameraRequested&&checkSelfPermission(android.Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){
            cameraRequested=false;root.post(()->{if(binding==token)token.scan();});
        }
        LinearLayout host=body,optional=box(false);
        TextView more=button("关联网站  ＋",paper,green,()->{});
        add(body,more,10);add(body,optional,0);
        optional.setVisibility(View.GONE);
        more.setOnClickListener(x->{boolean open=optional.getVisibility()==View.GONE;
            optional.setVisibility(open?View.VISIBLE:View.GONE);more.setText(open?"收起网站  −":"关联网站  ＋");});
        body=optional;
        note("多个域名用空格分隔");
        EditText sites=field("例如 github.com",false);
        sites.setText(r.optString("sites"));sites.setSingleLine(false);sites.setMaxLines(4);
        note("仅匹配 HTTPS 完整域名。请在设置中选择可信浏览器。");
        java.util.function.Supplier<String> extra=()->{Set<String> all=new LinkedHashSet<>();for(String[] pair:links)if(!pair[0].isEmpty())all.add(pair[0]+"|"+pair[1]);return TextUtils.join(" ",all);};
        draft=()->{
            try{seal(new JSONObject().put("totp",token.config).put("index",index).put("original",Records.identity(original)).put("name",name.getText().toString())
            .put("user",user.getText().toString()).put("pass",pwd.getText().toString()).put("sites",sites.getText().toString())
            .put("star",star.isSelected())
            .put("pkg",link[0]).put("sig",link[1]).put("extra",extra.get()));}catch(Exception ignored){}
        };
        body=host;
        if(restored!=null||!r.optString("sites").isEmpty())more.performClick();
        token.save=()->{
            if(binding!=token||v.rows==null)return;
            String login=user.getText().toString().trim();
            if(token.config==null&&login.isEmpty()){toast("请填写登录账号或添加动态验证码");user.requestFocus();return;}
            if(pwd.length()>0&&login.isEmpty()){toast("保存密码时请填写登录账号");user.requestFocus();return;}
            try {
                Set<String> hosts=new LinkedHashSet<>();
                for(String part:sites.getText().toString().trim().split("[\\s,，]+")){
                    if(part.isEmpty())continue;
                    String h=Fill.host(part);
                    if(h.isEmpty()){if(optional.getVisibility()==View.GONE)more.performClick();sites.requestFocus();toast("请输入有效域名或 HTTPS 网址");return;}
                    hosts.add(h);
                }
                String title=name.getText().toString().trim();
                if(title.isEmpty()&&!link[0].isEmpty())title=appName(link[0],"");
                if(title.isEmpty()&&token.config!=null)title=token.config.optString("issuer").trim();
                if(title.isEmpty()&&!hosts.isEmpty())title=hosts.iterator().next();
                if(title.isEmpty())title=login;
                if(title.isEmpty()){
                    Set<String> taken=new HashSet<>();
                    for(int i=0;i<v.rows.length();i++)taken.add(v.rows.optJSONObject(i).optString("name"));
                    int n=1;while(taken.contains("动态验证码 "+n))n++;
                    title="动态验证码 "+n;
                }
                JSONObject row=new JSONObject(original.toString()).put("totp",token.config).put("extra",extra.get()).put("sites",TextUtils.join(" ",hosts)).put("name",title).put("user",login)
                    .put("pass",pwd.getText().toString()).put("pkg",link[0]).put("sig",link[1]).put("star",star.isSelected());
                Runnable commit=()->{
                    if(binding!=token||v.rows==null)return;
                    try{
                        JSONArray a=new JSONArray(v.rows.toString());
                        a.put(index<0?a.length():index,Records.update(new JSONObject(original.toString()),row));
                        v.save(a);draft=null;
                        if(index>=0)detail(index);else{query="";position=0;home();}
                        toast("已保存");
                    }catch(Exception e){toast("保存失败，请检查存储空间或重新解锁");}
                };
                if(row.optString("pass").isEmpty()&&!original.optString("pass").isEmpty())
                    confirm("清空当前密码？","保存后将停止自动填充。旧密码将从当前记录中删除。","清空并保存",commit);
                else commit.run();
            }catch(Exception e){toast("保存失败，请检查存储空间");}
        };
        primary("保存",token.save);
        if(index>=0)secondary("移入回收站",()->confirm("移入回收站？","可在设置中恢复","移入",()->trash(index,true,false)));
    }
    String linkLabel(String[] link,List<String[]> links){
        if(link[0].isEmpty())return links.isEmpty()?"选择应用":"已关联 "+links.size()+" 个应用";
        return appName(link[0],link[0])+(links.isEmpty()?"":" 等 "+(links.size()+1)+" 个应用");
    }
    void choose(String[] link,TextView pick,boolean web,List<String[]> links){
        Map<String,String> selected=new LinkedHashMap<>();
        if(!link[0].isEmpty())selected.put(link[0],link[1]);
        for(String[] pair:links)selected.put(pair[0],pair[1]);
        PackageManager pm=getPackageManager();
        Intent query=web?new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://example.org")).addCategory(Intent.CATEGORY_BROWSABLE):
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String,String> names=new HashMap<>();
        for(ResolveInfo info:pm.queryIntentActivities(query,PackageManager.GET_RESOLVED_FILTER)){
            String pkg=info.activityInfo.packageName;
            if(pkg.equals(getPackageName())||(web&&(info.filter==null||info.filter.countDataAuthorities()!=0)))continue;
            names.put(pkg,info.activityInfo.applicationInfo.loadLabel(pm).toString());
        }
        for(String pkg:selected.keySet())names.putIfAbsent(pkg,pkg);
        List<String> all=new ArrayList<>(names.keySet()),visible=new ArrayList<>();
        java.text.Collator order=java.text.Collator.getInstance(Locale.CHINA);
        all.sort((a,b)->a.equals(b)?0:selected.containsKey(a)!=selected.containsKey(b)?(selected.containsKey(a)?-1:1):order.compare(names.get(a),names.get(b)));
        Sheet sheet=new Sheet();LinearLayout panel=sheet.panel;
        LinearLayout top=box(true);flex(top,label(web?"可信浏览器":"关联应用",22,ink,true));
        top.addView(button("取消",paper,green,sheet::dismiss));add(panel,top,0);
        LinearLayout old=body;body=panel;
        EditText search=field(web?"搜索浏览器":"搜索应用名称或包名",false);
        body=old;
        Feed lv=new Feed();
        panel.addView(lv,new LinearLayout.LayoutParams(-1,0,1));
        TextView empty=label(web?"未找到兼容的浏览器":"没有匹配的应用",16,muted,false);
        empty.setGravity(Gravity.CENTER);panel.addView(empty,new LinearLayout.LayoutParams(-1,0,1));lv.setEmptyView(empty);
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return visible.size();}
            public String getItem(int i){return visible.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                String pkg=getItem(i);
                LinearLayout line=box(true);line.setPadding(dp(4),dp(14),dp(4),dp(14));
                ImageView icon=new ImageView(Main.this);
                try{icon.setImageDrawable(pm.getApplicationIcon(pkg));}catch(Exception ignored){}
                line.addView(icon,dp(40),dp(40));
                LinearLayout info=box(false);info.setPadding(dp(14),0,dp(6),0);
                TextView title=label(names.get(pkg),16,ink,true),sub=label(pkg,12,muted,false);
                for(TextView text:new TextView[]{title,sub}){text.setSingleLine();text.setEllipsize(TextUtils.TruncateAt.END);}
                add(info,title,0);add(info,sub,4);flex(line,info);
                boolean marked=selected.containsKey(pkg);
                line.addView(new Mark(marked?6:5,marked?green:muted),dp(22),dp(22));
                if(marked)line.setBackground(shape(mint,16));return line;
            }
        };
        visible.addAll(all);lv.setAdapter(adapter);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){
                String term=s.toString().trim().toLowerCase(Locale.ROOT);
                visible.clear();
                for(String pkg:all)if((names.get(pkg)+" "+pkg).toLowerCase(Locale.ROOT).contains(term))visible.add(pkg);
                adapter.notifyDataSetChanged();lv.setSelection(0);
            }
        });
        java.util.function.Consumer<String> apply=pkg->{
            try{
                String sig=pkg.isEmpty()?"":Fill.signature(this,pkg);
                if(!web&&!pkg.isEmpty()&&Fill.browser(this,pkg)){toast("浏览器请在设置中关联，账号请填写网站域名");return;}
                String previous=link[0];link[0]=pkg;link[1]=sig;
                if(web){
                    SharedPreferences p=getSharedPreferences("web",0);
                    Set<String> trustedSet=Fill.browsers(this);
                    trustedSet.removeIf(x->x.startsWith(previous+"|")||x.startsWith(pkg+"|"));
                    if(!pkg.isEmpty())trustedSet.add(pkg+"|"+sig);
                    p.edit().remove("browser").putStringSet("trusted",trustedSet).apply();
                }
                if(pick!=null)pick.setText(pkg.isEmpty()?(web?"选择可信浏览器":"关联手机应用"):names.get(pkg));
                sheet.dismiss();if(web)browsers();
            }catch(Exception e){toast("无法确认应用签名");}
        };
        lv.setOnItemClickListener((p,x,i,id)->{
            String pkg=visible.get(i);
            if(web){
                sheet.dismiss();
                confirm("信任 "+names.get(pkg)+"？",pkg+"\n\n此浏览器将负责报告网页域名。请仅选择来源可靠的浏览器。","信任",()->apply.accept(pkg));
            }else if(selected.containsKey(pkg)){selected.remove(pkg);adapter.notifyDataSetChanged();}
            else try{
                if(Fill.browser(this,pkg)){search.setHint("浏览器请在设置中添加");search.setText("");return;}
                selected.put(pkg,Fill.signature(this,pkg));adapter.notifyDataSetChanged();
            }catch(Exception e){search.setText("");search.setHint("无法确认应用签名");}
        });
        if(!web)add(panel,button("完成",green,white,()->{
            links.clear();link[0]="";link[1]="";
            for(Map.Entry<String,String> e:selected.entrySet()){
                if(link[0].isEmpty()){link[0]=e.getKey();link[1]=e.getValue();}
                else links.add(new String[]{e.getKey(),e.getValue()});
            }
            pick.setText(linkLabel(link,links));sheet.dismiss();
        }),8);
        sheet.open((int)(getWindowManager().getCurrentWindowMetrics().getBounds().height()*.8));
    }
    String appName(String pkg,String fallback){
        try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}
        catch(Exception e){return pkg.isEmpty()?fallback:pkg;}
    }
    void copy(String value){copy(value,30000);}
    void copy(String value,long ttl){
        if(value.isEmpty())return;
        ClipboardManager cm=getSystemService(ClipboardManager.class);
        String id=UUID.randomUUID().toString();
        ClipData data=ClipData.newPlainText(id,value);
        PersistableBundle extra=new PersistableBundle();extra.putBoolean("android.content.extra.IS_SENSITIVE",true);
        data.getDescription().setExtras(extra);cm.setPrimaryClip(data);toast("已复制");
        clip=id;deadline=SystemClock.elapsedRealtime()+ttl;
        timer.postDelayed(this::clearClip,ttl);
    }
    String clip;long deadline;
    public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)clearClip();}
    void clearClip(){
        if(clip==null||SystemClock.elapsedRealtime()<deadline||!hasWindowFocus())return;
        ClipboardManager cm=getSystemService(ClipboardManager.class);
        String id=clip;clip=null;
            ClipDescription desc=cm.getPrimaryClipDescription();
            if(desc!=null&&id.equals(desc.getLabel()))cm.clearPrimaryClip();

    }
    String randomPassword(int length,boolean symbols){
        String[] groups={"ABCDEFGHJKLMNPQRSTUVWXYZ","abcdefghijkmnopqrstuvwxyz","23456789","!@#$%&*+-_?"};
        String pool="";List<Character> chars=new ArrayList<>();
        for(int i=0;i<(symbols?4:3);i++){
            String g=groups[i];pool+=g;chars.add(g.charAt(Vault.random.nextInt(g.length())));
        }
        while(chars.size()<length)chars.add(pool.charAt(Vault.random.nextInt(pool.length())));
        Collections.shuffle(chars,Vault.random);StringBuilder text=new StringBuilder();
        for(char c:chars)text.append(c);return text.toString();
    }
    void generator(EditText pwd){
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(pwd.getWindowToken(),0);
        Sheet sheet=new Sheet();LinearLayout panel=sheet.panel;
        ScrollView viewport=new ScrollView(this);LinearLayout content=box(false);viewport.addView(content);
        panel.addView(viewport,new LinearLayout.LayoutParams(-1,-2,1));
        add(content,label("生成密码",22,ink,true),4);
        TextView value=label("",21,lime,true);value.setTypeface(Typeface.MONOSPACE);value.setBackground(shape(green,18));
        value.setPadding(dp(16),dp(20),dp(16),dp(20));value.setTextDirection(View.TEXT_DIRECTION_LTR);press(value);value.setOnClickListener(x->copy(value.getText().toString()));add(content,value,16);
        TextView length=label("",16,ink,true);add(content,length,18);
        Range range=new Range();range.move(prefs().getInt("length",20));add(content,range,0);
        Flip symbols=new Flip("包含特殊符号",prefs().getBoolean("special",true));add(content,symbols,4);
        Runnable roll=()->{length.setText("长度    "+range.level+" 位");value.setText(randomPassword(range.level,symbols.checked));};
        range.changed=roll;symbols.changed=roll;roll.run();
        LinearLayout actions=box(true);add(panel,actions,18);
        flex(actions,button("换一个",white,green,roll));actions.addView(new View(this),dp(10),1);
        flex(actions,button(pwd.length()==0?"使用密码":"替换密码",green,white,()->{
            prefs().edit().putInt("length",range.level).putBoolean("special",symbols.checked).apply();
            pwd.setText(value.getText());pwd.setSelection(pwd.length());sheet.dismiss();
        }));
        sheet.open(-2);
    }
    LinearLayout group;
    void block(String title){
        if(!title.isEmpty())add(body,label(title,14,muted,true),24);
        group=box(false);group.setBackground(shape(white,20));add(body,group,10);
    }
    void line(View row){
        if(group.getChildCount()>0){
            View rule=new View(this);rule.setBackgroundColor(edge());
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,1);p.setMarginStart(dp(16));p.setMarginEnd(dp(16));group.addView(rule,p);
        }
        add(group,row,0);
    }
    void row(int icon,String title,String info,Runnable action){
        LinearLayout tile=box(true);tile.setPadding(dp(16),dp(15),dp(14),dp(15));tile.setMinimumHeight(dp(57));
        if(icon>=0){
            Mark mark=new Mark(icon,green);
            FrameLayout wrap=new FrameLayout(this);wrap.setBackground(shape(mint,14));
            wrap.addView(mark,new FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER));tile.addView(wrap,dp(43),dp(43));
            LinearLayout copy=box(false);copy.setPadding(dp(14),0,dp(5),0);
            add(copy,label(title,17,ink,true),0);add(copy,label(info,13,muted,false),4);flex(tile,copy);
        }else{
            flex(tile,label(title,16,ink,false));
            if(!info.isEmpty()){TextView summary=label(info,14,muted,false);summary.setMaxWidth(dp(119));tile.addView(summary);}
        }
        tile.addView(new Mark(5,muted),dp(19),dp(19));press(tile);tile.setOnClickListener(v->action.run());line(tile);
    }
    void item(String title,Runnable action){row(-1,title,"",action);}
    boolean service(){return getSystemService(AutofillManager.class).hasEnabledAutofillServices();}
    void settings(){
        page("设置",this::home);
        block("自动填充");
        row(-1,"系统自动填充",service()?"已开启":"去开启",()->{
            try{returning=true;startActivity(new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,android.net.Uri.parse("package:"+getPackageName())));}
            catch(Exception e){returning=false;toast("请在系统设置中搜索「自动填充」");}
        });
        row(-1,"可信浏览器",Fill.browsers(this).size()+" 个",this::browsers);
        block("数据");
        item("导出备份",this::exportBackup);item("导入备份",this::restore);
        int count=0;for(int i=0;i<v.rows.length();i++)if(v.rows.optJSONObject(i).optBoolean("deleted"))count++;
        row(-1,"回收站",count==0?"":count+" 条",this::bin);
        TextView footer=label("LocalPass 1.9.3   ·   仅存储于本地",13,muted,false);footer.setGravity(Gravity.CENTER);add(body,footer,24);
    }

    boolean returning;
    protected void onResume(){
        super.onResume();
        if(returning&&v.rows!=null){returning=false;settings();}
    }
    void browsers(){
        page("可信浏览器",this::settings);note("仅添加你信任的浏览器。网页需要匹配账号中保存的完整域名。");
        block("");
        for(String item:Fill.browsers(this)){
            String[] selected=item.split("[|]",-1);
            row(-1,appName(selected[0],selected[0]),"移除",()->confirm("移除信任？",selected[0],"移除",()->{
                Set<String> set=Fill.browsers(this);set.remove(item);
                getSharedPreferences("web",0).edit().remove("browser").putStringSet("trusted",set).apply();browsers();
            }));
        }
        primary("添加浏览器",()->choose(new String[]{"",""},null,true,new ArrayList<>()));
    }
    void restore(){if(!busy)picker(2);}
    void picker(int code){
        Intent i=new Intent(code==1?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(code==1?"application/octet-stream":"*/*");
        if(code==1)i.putExtra(Intent.EXTRA_TITLE,"LocalPass-"+System.currentTimeMillis()+".lp");
        try{startActivityForResult(i,code);}catch(Exception e){toast("没有可用的文件管理器");}
    }
    protected void onActivityResult(int code,int result,Intent intent){
        super.onActivityResult(code,result,intent);
        if(result!=RESULT_OK||intent==null||intent.getData()==null)return;
        if(code==84){
            if(binding!=null)binding.photo(intent.getData());
            else if(sealed!=null)pendingPhoto=intent.getData();
            else toast("编辑已过期，请重新选择图片");
            return;
        }
        byte[] data=exportBytes;exportBytes=null;
        if(code==1&&data==null){toast("请重新导出");return;}
        if(code==2){attempt=epoch;busy=true;page("正在读取备份…",null);}
        int token=epoch;
        new Thread(()->{
        try{
            if(code==1){
                try(OutputStream out=getContentResolver().openOutputStream(intent.getData(),"wt")){out.write(data);}
                prefs().edit().putLong("backup",System.currentTimeMillis()).apply();runOnUiThread(()->toast("已导出加密备份"));
            }else if(code==2){
                try(InputStream in=getContentResolver().openInputStream(intent.getData())){
                    ByteArrayOutputStream buf=new ByteArrayOutputStream();byte[] bytes=new byte[8192];int n;
                    while((n=in.read(bytes))!=-1){if(buf.size()+n>4194304)throw new IOException();buf.write(bytes,0,n);}
                    runOnUiThread(()->{if(epoch==token){busy=false;pending=buf.toByteArray();importing=true;if(v.rows!=null)backupPrompt();else{gate();if(Session.resume(v))opened();else bio(false);}}});
                }
            }
        }catch(Exception e){runOnUiThread(()->{if(token==epoch&&code==2){busy=false;lock();}toast("文件读写失败");});}
        }).start();
    }
}
