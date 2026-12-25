package pass.local;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.biometrics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import javax.crypto.Cipher;

abstract class Screen extends Activity {
    int green=0xff124e43, ink=0xff172f29, muted=0xff536d65, paper=0xfff4f7f4,
        white=Color.WHITE, mint=0xffd8f4df, lime=0xffcafab0;
    Vault v;
    LinearLayout root,body;
    ScrollView scroll;
    Runnable back;
    byte[] pending;
    boolean active,busy;
    int epoch;
    CancellationSignal signal;
    Dialog dialog;
    SharedPreferences prefs(){return getSharedPreferences("options",0);}
    boolean dark;
    boolean opt(String k){return prefs().getBoolean(k,true);}
    void preview(Vault next){next.clear();}

    Handler timer=new Handler(Looper.getMainLooper());

    abstract void home();
    boolean filling(){return this instanceof Unlock;}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    LinearLayout box(boolean horizontal){
        LinearLayout l=new LinearLayout(this);
        l.setBaselineAligned(false);l.setOrientation(horizontal?0:1); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    void add(LinearLayout parent,View child,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(gap); parent.addView(child,p);
    }
    void flex(LinearLayout l,View a){
        l.addView(a,new LinearLayout.LayoutParams(0,-2,1));
    }
    TextView label(String s,int size,int color,boolean bold){
        TextView t=new TextView(this); t.setIncludeFontPadding(false); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(2),1); return t;
    }
    void note(String s){add(body,label(s,14,muted,false),10);}
    int edge(){return dark?0xff34463f:0xffe0e9e4;}
    int subdued(){return dark?0xff50655d:0xffcbd9d1;}
    void press(View v){
        v.setFocusable(true);
        v.setOnTouchListener((a,e)->{
            int action=e.getActionMasked();
            if(action==0||action==1||action==3){
                float scale=action==0?.974f:1;
                a.animate().scaleX(scale).scaleY(scale).alpha(action==0?.76f:1).setDuration(action==0?75:140).start();
            }
            return false;
        });
    }
    class Action extends TextView{
        Action(String title,int bg,int fg,Runnable click){
            super(Screen.this);
            setIncludeFontPadding(false);setText(title);setTextColor(fg);setTextSize(15);setTypeface(Typeface.create("sans-serif-medium",0));
            setGravity(Gravity.CENTER);setMinHeight(dp(50));setPadding(dp(13),dp(10),dp(13),dp(10));
            GradientDrawable face=shape(bg,16);
            if(bg==white)face.setStroke(dp(1),edge());
            setBackground(face);press(this);setOnClickListener(x->click.run());
        }
        public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
    }
    TextView button(String s,int bg,int fg,Runnable action){return new Action(s,bg,fg,action);}
    void primary(String s,Runnable r){add(body,button(s,green,white,r),20);}
    void secondary(String s,Runnable r){add(body,button(s,white,green,r),10);}
    class Entry extends EditText{
        Entry(String hint,boolean secret){
            super(Screen.this);
            setHint(hint);setHintTextColor(muted);setTextColor(ink);setTextSize(16);setSingleLine();
            setInputType(1|(secret?128:InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
            setTypeface(Typeface.DEFAULT);setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            GradientDrawable cursor=shape(green,1);cursor.setSize(dp(2),dp(22));setTextCursorDrawable(cursor);
            setHighlightColor(dark?0x5559bc90:0x33319978);setMinHeight(dp(54));
            setPadding(dp(16),dp(14),dp(16),dp(14));setSaveEnabled(false);
            frame(false);setOnFocusChangeListener((x,f)->frame(f));
        }
        void frame(boolean focused){
            GradientDrawable bg=shape(white,15);bg.setStroke(dp(focused?2:1),focused?green:edge());setBackground(bg);
        }
    }
    EditText field(String hint,boolean secret){Entry e=new Entry(hint,secret);add(body,e,10);return e;}
    TextView message;
    void toast(String text){
        FrameLayout layer=findViewById(android.R.id.content);
        if(message!=null)layer.removeView(message);
        TextView t=label(text,14,paper,true);message=t;t.setGravity(Gravity.CENTER);
        t.setBackground(shape(ink,18));t.setPadding(dp(18),dp(13),dp(18),dp(13));t.setElevation(dp(8));
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        p.setMargins(dp(18),0,dp(18),dp(88)+root.getPaddingBottom());layer.addView(t,p);
        t.setTranslationY(dp(12));t.animate().translationY(0).setDuration(140).start();
        t.postDelayed(()->t.animate().alpha(0).setDuration(160).withEndAction(()->{
            layer.removeView(t);if(message==t)message=null;
        }).start(),2300);
    }
    class Flip extends TextView{
        boolean checked;
        float progress;
        android.animation.ValueAnimator motion;
        Runnable changed;
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Flip(String title,boolean initial){
            super(Screen.this);checked=initial;progress=initial?1:0;
            setIncludeFontPadding(false);setText(title);setTextColor(ink);setTextSize(16);setGravity(Gravity.CENTER_VERTICAL);
            setMinHeight(dp(56));setPadding(dp(16),dp(10),dp(75),dp(10));setBackground(shape(white,15));
            press(this);setOnClickListener(x->{setChecked(!checked);if(changed!=null)changed.run();});
        }
        boolean isChecked(){return checked;}
        void setChecked(boolean on){
            checked=on;if(motion!=null)motion.cancel();
            motion=android.animation.ValueAnimator.ofFloat(progress,on?1:0);motion.setDuration(165);
            motion.addUpdateListener(m->{progress=(float)m.getAnimatedValue();invalidate();});motion.start();
        }
        protected void onDraw(Canvas c){
            super.onDraw(c);float y=getHeight()/2f,x=getWidth()-dp(62);
            paint.setColor((int)new android.animation.ArgbEvaluator().evaluate(progress,subdued(),green));
            c.drawRoundRect(x,y-dp(13),x+dp(46),y+dp(13),dp(13),dp(13),paint);
            paint.setColor(white);c.drawCircle(x+dp(13)+progress*dp(20),y,dp(10),paint);
        }
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo n){
            super.onInitializeAccessibilityNodeInfo(n);n.setClassName("android.widget.Switch");n.setCheckable(true);n.setChecked(checked);
        }
    }
    class Range extends View{
        int level=20;
        Runnable changed;
        Paint paint=new Paint(1);
        Range(){
            super(Screen.this);setMinimumHeight(dp(52));setFocusable(true);setClickable(true);
            setContentDescription("密码长度，20 位");
        }
        int getProgress(){return level;}
        void move(int n){
            n=Math.max(8,Math.min(64,n));if(level==n)return;
            level=n;invalidate();setContentDescription("密码长度，"+n+" 位");if(changed!=null)changed.run();
        }
        protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),dp(52));}
        protected void onDraw(Canvas c){
            float x=dp(14),y=getHeight()/2f,end=getWidth()-x,pos=x+(end-x)*(level-8)/56f;
            paint.setColor(edge());c.drawRoundRect(x,y-dp(4),end,y+dp(4),dp(4),dp(4),paint);
            paint.setColor(green);c.drawRoundRect(x,y-dp(4),pos,y+dp(4),dp(4),dp(4),paint);
            c.drawCircle(pos,y,dp(12),paint);paint.setColor(white);c.drawCircle(pos,y,dp(6),paint);
        }
        public boolean onTouchEvent(MotionEvent e){
            int a=e.getActionMasked();getParent().requestDisallowInterceptTouchEvent(a==0||a==2);
            if(a!=3)move(8+Math.round(56*(e.getX()-dp(14))/Math.max(1,getWidth()-dp(28))));
            if(a==1)performClick();return true;
        }
        public boolean onKeyDown(int k,KeyEvent e){if(k==21||k==22){move(level+(k==21?-1:1));return true;}return super.onKeyDown(k,e);}
    }
    class Mark extends View{
        int kind,color;
        Paint p=new Paint(1);
        Mark(int type,int tint){super(Screen.this);kind=type;color=tint;}
        protected void onDraw(Canvas c){
            c.scale(getWidth()/24f,getHeight()/24f);p.setColor(color);p.setStrokeWidth(1.85f);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            Path a=new Path();
            switch(kind){
                case 0:c.drawRoundRect(4,10,20,21,3,3,p);c.drawArc(7,3,17,15,180,180,false,p);c.drawLine(12,14,12,17,p);break;
                case 1:c.drawCircle(8,9,5,p);c.drawLine(12,12,20,20,p);c.drawLine(16,16,19,13,p);break;
                case 2:for(int j=0;j<3;j++){float y=5+j*7,x=j==1?15:9;c.drawLine(3,y,x-3,y,p);c.drawLine(x+3,y,21,y,p);c.drawCircle(x,y,2.5f,p);}break;
                case 3:c.drawCircle(12,12,9,p);a.addArc(new RectF(5,5,19,19),90,180);a.close();p.setStyle(Paint.Style.FILL);break;
                case 4:c.drawRoundRect(3,4,21,9,2,2,p);c.drawRoundRect(5,9,19,21,2,2,p);c.drawLine(10,13,14,13,p);break;
                case 5:a.moveTo(9,6);a.lineTo(15,12);a.lineTo(9,18);break;
                case 6:a.moveTo(4,12);a.lineTo(10,18);a.lineTo(20,6);break;
                case 8:case 9:
                    a.moveTo(2,12);a.quadTo(12,-2,22,12);a.quadTo(12,26,2,12);a.close();
                    c.drawCircle(12,12,3,p);if(kind==9)c.drawLine(4,4,20,20,p);break;
                case 7:c.drawRoundRect(3,3,21,21,5,5,p); c.drawCircle(12,12,.65f,p);for(int j=0;j<4;j++)c.drawCircle(7+(j%2)*10,7+(j/2)*10,0.65f,p);break;
            }c.drawPath(a,p);
        }
    }
    void page(String title,Runnable prev){
        back=prev;
        root.animate().cancel();root.setAlpha(.82f);root.animate().alpha(1f).setDuration(140).start();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        root.removeAllViews();
        scroll=new ScrollView(this);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=box(false); body.setPadding(dp(22),dp(20),dp(22),dp(32)); scroll.addView(body);
        if(prev==null){
            LinearLayout bar=box(true);add(body,bar,0);
            ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.logo);
            bar.addView(logo,dp(32),dp(32));flex(bar,label("   LocalPass",17,green,true));
        }
        add(body,label(title,30,ink,true),prev==null?22:6);
    }
    void enrolled(){home();}
    void applyPalette(){
        green=0xff124e43;ink=0xff172f29;muted=0xff536d65;paper=0xfff4f7f4;white=Color.WHITE;mint=0xffd8f4df;lime=0xffcafab0;
        dark=(getResources().getConfiguration().uiMode&48)==32;
        if(dark){green=0xff93ddbb;ink=0xffeffaf4;muted=0xffa8c5ba;paper=0xff101917;white=0xff1d2c28;mint=0xff274539;lime=0xff153128;}
    }
    void protect(Window window){window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);}
    protected void onCreate(Bundle b){
        super.onCreate(b);
        protect(getWindow());
        getWindow().setDecorFitsSystemWindows(false);
        applyPalette();
        root=box(false); root.setBackgroundColor(paper);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setOnApplyWindowInsetsListener((view,i)->{
            if(view.getWindowInsetsController()!=null)view.getWindowInsetsController().setSystemBarsAppearance(dark?0:24,24);
            Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
            view.setPadding(a.left,a.top,a.right,a.bottom); return i;
        });
        if(filling()){
            getWindow().setGravity(Gravity.BOTTOM);
            getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            getWindow().setDimAmount(.38f);
            root.setBackground(shape(paper,26));
        }
        setContentView(root); v=new Vault(this);
        if(filling())getWindow().setLayout(-1,(int)(getWindowManager().getCurrentWindowMetrics().getBounds().height()*.76));
        gate();
    }
    protected void onStart(){super.onStart();active=true;}
    protected void onResume(){
        super.onResume();
        if(!isFinishing()&&!filling()&&v.rows==null&&!busy&&signal==null&&pending==null&&!v.file.getBaseFile().exists())gate();
        if(!isFinishing()&&pending==null&&v.rows==null&&v.file.getBaseFile().exists()
                &&v.bio.getBaseFile().exists()&&attempt!=epoch){
            attempt=epoch;
            if(Session.resume(v))opened();else bio(false);
        }
    }
    int attempt=-1;
    protected void onStop(){
        active=false;onBackground();
        super.onStop();
    }
    void onBackground(){lock();}
    void lock(){
        epoch++; busy=false;
        if(signal!=null)signal.cancel(); signal=null;
        if(dialog!=null)dialog.dismiss();
        v.clear();pending=null;importing=false;
        if(filling())finish(); else if(!isFinishing())gate();
    }
    public void onBackPressed(){if(busy)return;if(back!=null)back.run();else finish();}
    void restore(){}
    boolean importing;
    void gate(){
        if(filling()&&!v.file.getBaseFile().exists()){finish();return;}
        boolean fresh=!v.file.getBaseFile().exists();
        page(fresh?"创建密码库":"欢迎回来",null);
        if(!fresh){
            note("使用指纹或强生物识别解锁");
            primary("生物识别解锁",()->bio(false));return;
        }
        int status=biometricStatus();
        if(status==BiometricManager.BIOMETRIC_SUCCESS){
            note("已检测到可用的强生物识别。创建后请及时导出加密备份。");
            primary("验证并创建",()->bio(true));
        }else if(status==BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED){
            note("请先设置锁屏密码并录入指纹，返回后即可创建密码库。");
            primary("录入指纹",this::openEnrollment);
        }else{
            note(status==BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE?
                "未检测到支持强生物识别的硬件。普通人脸解锁可能无法用于密码库。":"暂时无法使用强生物识别，请检查系统安全设置后重试。");
            primary("重新检测",this::gate);
        }
    }
    int biometricStatus(){
        try{return getSystemService(BiometricManager.class).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);}
        catch(RuntimeException e){return BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE;}
    }
    void openEnrollment(){
        String[] paths={android.provider.Settings.ACTION_BIOMETRIC_ENROLL,
            android.provider.Settings.ACTION_FINGERPRINT_ENROLL,
            android.provider.Settings.ACTION_SECURITY_SETTINGS,android.provider.Settings.ACTION_SETTINGS};
        for(int i=0;i<paths.length;i++){
            Intent intent=new Intent(paths[i]);
            if(i==0)intent.putExtra(android.provider.Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BiometricManager.Authenticators.BIOMETRIC_STRONG);
            try{startActivity(intent);return;}
            catch(ActivityNotFoundException|SecurityException ignored){}
        }
        toast("请手动打开设置并搜索「指纹解锁」");
    }
    void opened(){
        if(importing&&pending!=null){backupPrompt();return;}
        home();
    }
    void backupPrompt(){
        page("导入备份",this::lock);
        note("输入导出时设置的备份口令。");
        EditText pw=field("备份口令",true);
        primary("预览备份",()->{
            if(busy)return;
            busy=true;int token=epoch;byte[] data=pending;
            String password=pw.getText().toString();Vault next=new Vault(this);
            new Thread(()->{
                try{
                    next.open(password,data);
                    runOnUiThread(()->{
                        if(token!=epoch||!active){next.clear();return;}
                        busy=false;pending=null;importing=false;preview(next);
                    });
                }catch(Exception e){next.clear();runOnUiThread(()->{if(token==epoch){busy=false;toast("请检查备份文件和口令");}});}
            }).start();
        });
    }
    void bio(boolean enroll){
        if(busy||signal!=null)return;
        if(enroll&&biometricStatus()!=BiometricManager.BIOMETRIC_SUCCESS){gate();return;}
        try {
            int token=epoch;
            Cipher cipher=v.biometric(enroll);
            CancellationSignal current=new CancellationSignal(); signal=current;
            new BiometricPrompt.Builder(this).setTitle(enroll?"创建密码库":"解锁 LocalPass")
                .setSubtitle(filling()?getIntent().getStringExtra("target"):"本地密码库")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton("取消",getMainExecutor(),(d,i)->{if(signal==current)signal=null;}).build()
                .authenticate(new BiometricPrompt.CryptoObject(cipher),signal,getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback(){
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r){
                            if(token!=epoch||!active||signal!=current)return;
                            signal=null;
                            try { v.authenticated(r.getCryptoObject().getCipher(),enroll);Session.remember(Screen.this,v);opened(); }
                            catch(Exception e){v.clear();gate();toast("解锁失败，请检查生物识别或备份");}
                        }
                        public void onAuthenticationError(int code,CharSequence msg){if(signal==current){signal=null;if(active)toast(msg.toString());}}
                    });
        }catch(Exception e){signal=null;toast("请检查系统强生物识别设置，密钥失效需使用独立备份恢复");}
    }
}
