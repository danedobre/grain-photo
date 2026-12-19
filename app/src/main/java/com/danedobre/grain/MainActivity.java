package com.danedobre.grain;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.media.MediaScannerConnection;
import android.view.accessibility.AccessibilityNodeInfo;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {
    static final int BG=Color.rgb(13,13,15), CARD=Color.rgb(24,24,27), CARD2=Color.rgb(34,34,38);
    static final int AMBER=Color.rgb(245,197,24), TEXT=Color.rgb(245,245,245), MUTED=Color.rgb(160,160,168);
    private ImageView image; private TextView amount, hint;
    private GrainSlider slider; private Button[] sizeButtons=new Button[3], presetButtons=new Button[3];
    private Bitmap original, rendered, previewSrc; private boolean isSample=true;
    private long seed=42L; private int grainSize=2, activePreset=-1;
    private final AtomicInteger renderGen=new AtomicInteger();
    private final ExecutorService exec=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Runnable pending;
    private static final int PICK=1, PERM=2;
    private Uri pickedUri; private boolean pendingShare, compact;
    private ValueAnimator sliderAnim;

    protected void onCreate(Bundle s){
        super.onCreate(s);
        android.util.DisplayMetrics dm=getResources().getDisplayMetrics();
        compact=(dm.heightPixels/dm.density)<700 || (dm.widthPixels/dm.density)<340;
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG); root.setPadding(dp(compact?14:20),dp(compact?16:26),dp(compact?14:20),dp(compact?12:18));

        LinearLayout head=new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text("GRAIN",28,TEXT,true); title.setLetterSpacing(0.22f);
        head.addView(title,new LinearLayout.LayoutParams(0,-2,1f));
        TextView badge=text("  NO ADS  ",11,Color.BLACK,true);
        badge.setBackground(round(AMBER,99)); badge.setPadding(dp(10),dp(5),dp(10),dp(5));
        head.addView(badge); root.addView(head);
        TextView sub=text("One photo. One slider. Film grain.",15,MUTED,false);
        sub.setPadding(0,dp(3),0,dp(compact?10:16)); sub.setSingleLine(true); sub.setAutoSizeTextTypeUniformWithConfiguration(12,15,1,android.util.TypedValue.COMPLEX_UNIT_SP); root.addView(sub);

        FrameLayout frame=new FrameLayout(this);
        frame.setBackground(round(CARD,28)); frame.setClipToOutline(true);
        frame.setOutlineProvider(new ViewOutlineProvider(){
            public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(28));}});
        frame.setLayoutParams(new LinearLayout.LayoutParams(-1,0,1f));
        image=new ImageView(this); image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));
        image.setContentDescription("Photo with film grain applied. Press and hold to see the original.");
        hint=text("Sample photo - tap to pick yours",12,Color.WHITE,true);
        hint.setBackground(round(Color.argb(150,0,0,0),99)); hint.setPadding(dp(12),dp(6),dp(12),dp(6)); hint.setSingleLine(true); hint.setGravity(Gravity.CENTER); hint.setAutoSizeTextTypeUniformWithConfiguration(10,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        hp.bottomMargin=dp(14); hp.leftMargin=dp(12); hp.rightMargin=dp(12); hint.setLayoutParams(hp);
        frame.addView(image); frame.addView(hint); root.addView(frame);
        image.setOnTouchListener((v,e)->{
            if(original==null) return false;
            if(isSample && e.getAction()==MotionEvent.ACTION_UP){pick();return true;}
            if(e.getAction()==MotionEvent.ACTION_DOWN){image.setImageBitmap(original);hint.setText("Original");return true;}
            if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_CANCEL){
                if(rendered!=null)image.setImageBitmap(rendered);hint.setText(isSample?"Sample photo - tap to pick yours":"Hold photo to compare");return true;}
            return false;
        });

        LinearLayout sheet=new LinearLayout(this); sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(round(CARD,28)); sheet.setPadding(dp(compact?14:20),dp(compact?12:16),dp(compact?14:20),dp(compact?12:18));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2); sp.topMargin=dp(compact?10:16);
        sheet.setLayoutParams(sp);

        LinearLayout lab=new LinearLayout(this); lab.setGravity(Gravity.CENTER_VERTICAL);
        TextView gl=text("Grain intensity",16,TEXT,true);
        lab.addView(gl,new LinearLayout.LayoutParams(0,-2,1f));
        amount=text("35",22,AMBER,true); lab.addView(amount); sheet.addView(lab);

        slider=new GrainSlider(this);
        SharedPreferences prefs=getSharedPreferences("grain",MODE_PRIVATE);
        grainSize=prefs.getInt("size",2); int start=prefs.getInt("amount",35);
        slider.setValue(start); amount.setText(String.valueOf(start));
        slider.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(compact?56:64)));
        slider.listener=(v,fromUser)->{amount.setText(String.valueOf(v)); if(fromUser){clearPreset(); scheduleRender();}};
        sheet.addView(slider);
        LinearLayout ends=new LinearLayout(this);
        TextView a=text("A little",13,MUTED,false); a.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
        ends.addView(a); ends.addView(text("A lot",13,MUTED,false)); sheet.addView(ends);

        sheet.addView(segment(new String[]{"Fine","Medium","Coarse"},sizeButtons,i->{
            grainSize=new int[]{1,2,4}[i]; clearPreset(); updateSeg(sizeButtons,i); haptic(); persist(); renderNow();},grainSize==1?0:grainSize==4?2:1));
        sheet.addView(segment(new String[]{"Subtle","Classic","Heavy"},presetButtons,i->applyPreset(i),-1));

        LinearLayout row=new LinearLayout(this); row.setPadding(0,dp(12),0,0);
        row.addView(action("Pick photo",true,1.45f,v->pick()));
        row.addView(action("Shuffle",false,1.15f,v->{seed=System.nanoTime();haptic();renderNow();}));
        row.addView(action("Save",false,0.85f,v->save(false)));
        row.addView(action("Share",false,0.95f,v->save(true)));
        sheet.addView(row); root.addView(sheet);
        setContentView(root); demo();
    }

    private LinearLayout segment(String[] names,Button[] btns,java.util.function.IntConsumer onPick,int selected){
        LinearLayout seg=new LinearLayout(this); seg.setBackground(round(CARD2,99)); seg.setPadding(dp(4),dp(4),dp(4),dp(4));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(compact?48:52)); lp.topMargin=dp(compact?8:12); seg.setLayoutParams(lp);
        for(int i=0;i<3;i++){final int idx=i; Button b=new Button(this);
            b.setText(names[i]); b.setAllCaps(false); b.setTextSize(15); b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setStateListAnimator(null); b.setElevation(0);
            b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(dp(4),0,dp(4),0); b.setSingleLine(true);
            b.setAutoSizeTextTypeUniformWithConfiguration(9,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            b.setLayoutParams(new LinearLayout.LayoutParams(0,-1,1f));
            b.setOnClickListener(v->onPick.accept(idx)); btns[i]=b; seg.addView(b);}
        updateSeg(btns,selected); return seg;
    }
    private void updateSeg(Button[] btns,int sel){
        for(int i=0;i<3;i++){boolean on=i==sel;
            btns[i].setBackground(on?round(AMBER,99):round(Color.TRANSPARENT,99));
            btns[i].setTextColor(on?Color.BLACK:MUTED);}}
    private Button action(String t,boolean primary,float weight,View.OnClickListener c){
        Button b=new Button(this); b.setText(t); b.setAllCaps(false); b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD); b.setStateListAnimator(null); b.setElevation(0);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(dp(4),0,dp(4),0); b.setSingleLine(true);
        b.setAutoSizeTextTypeUniformWithConfiguration(9,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        b.setTextColor(primary?Color.BLACK:TEXT);
        b.setBackground(round(primary?AMBER:CARD2,99));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(compact?52:56),weight);
        lp.setMargins(dp(3),0,dp(3),0); b.setLayoutParams(lp); b.setOnClickListener(c); return b;
    }
    private void applyPreset(int i){
        int[][] p={{18,1},{35,2},{70,4}}; activePreset=i; updateSeg(presetButtons,i);
        grainSize=p[i][1]; updateSeg(sizeButtons,i); haptic(); persist();
        animateSlider(p[i][0]);
    }
    private void clearPreset(){if(activePreset!=-1){activePreset=-1;updateSeg(presetButtons,-1);}}
    private void animateSlider(int to){
        if(sliderAnim!=null)sliderAnim.cancel();
        ValueAnimator va=ValueAnimator.ofInt(slider.getValue(),to); sliderAnim=va; va.setDuration(350);
        va.setInterpolator(new DecelerateInterpolator());
        va.addUpdateListener(a->{int v=(int)a.getAnimatedValue();slider.setValue(v);amount.setText(String.valueOf(v));scheduleRender();});
        va.start();
    }
    private void pick(){
        Intent i=new Intent(Intent.ACTION_GET_CONTENT); i.setType("image/*");
        startActivityForResult(Intent.createChooser(i,"Pick a photo"),PICK);
    }
    private void demo(){
        Bitmap b=Bitmap.createBitmap(1000,1250,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b); Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0,0,0,1250,Color.rgb(250,205,60),Color.rgb(185,65,45),Shader.TileMode.CLAMP));
        c.drawRect(0,0,1000,1250,p); p.setShader(null);
        p.setColor(Color.rgb(28,28,42)); c.drawCircle(720,340,165,p);
        p.setColor(Color.rgb(18,18,24)); Path path=new Path();
        path.moveTo(0,1250);path.lineTo(0,860);path.lineTo(330,580);path.lineTo(580,860);
        path.lineTo(800,620);path.lineTo(1000,880);path.lineTo(1000,1250);path.close();c.drawPath(path,p);
        setOriginal(b);
    }
    private void setOriginal(Bitmap b){original=b;previewSrc=scale(b,1100);renderNow();}
    protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(req==PICK&&res==RESULT_OK&&data!=null&&data.getData()!=null)load(data.getData());
    }
    private void load(Uri uri){
        exec.execute(()->{try{
            Bitmap scaled=decodeUri(uri,2048);
            ui.post(()->{pickedUri=uri;isSample=false;hint.setText("Hold photo to compare");setOriginal(scaled);toast("Photo loaded");});
        }catch(Exception e){ui.post(()->toast("Could not open that photo"));}});
    }
    /** Decode with downsampling (no full-res OOM) and full EXIF orientation incl. flips. */
    private Bitmap decodeUri(Uri uri,int maxDim) throws IOException {
        int rot=0; boolean flipH=false,flipV=false;
        try(InputStream in=getContentResolver().openInputStream(uri)){
            ExifInterface ex=new ExifInterface(in);
            int o=ex.getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);
            rot=o==ExifInterface.ORIENTATION_ROTATE_90?90
               :o==ExifInterface.ORIENTATION_ROTATE_180?180
               :o==ExifInterface.ORIENTATION_ROTATE_270||o==ExifInterface.ORIENTATION_TRANSPOSE||o==ExifInterface.ORIENTATION_TRANSVERSE?270:0;
            flipH=o==ExifInterface.ORIENTATION_FLIP_HORIZONTAL||o==ExifInterface.ORIENTATION_TRANSPOSE;
            flipV=o==ExifInterface.ORIENTATION_FLIP_VERTICAL||o==ExifInterface.ORIENTATION_TRANSVERSE;
        }catch(Exception ignored){}
        BitmapFactory.Options bounds=new BitmapFactory.Options(); bounds.inJustDecodeBounds=true;
        try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,bounds);}
        if(bounds.outWidth<=0)throw new IOException("decode");
        int sample=1;
        while(Math.max(bounds.outWidth,bounds.outHeight)/sample>maxDim*3/2)sample*=2;
        BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inSampleSize=sample;
        Bitmap bmp;
        try(InputStream in=getContentResolver().openInputStream(uri)){bmp=BitmapFactory.decodeStream(in,null,opts);}
        if(bmp==null)throw new IOException("decode");
        bmp=scale(bmp,maxDim);
        long pxCount=(long)bmp.getWidth()*bmp.getHeight();
        if(pxCount>12000000L){double r=Math.sqrt(12000000.0/pxCount);
            bmp=Bitmap.createScaledBitmap(bmp,Math.max(1,(int)(bmp.getWidth()*r)),Math.max(1,(int)(bmp.getHeight()*r)),true);}
        if(rot!=0||flipH||flipV){Matrix m=new Matrix();
            if(flipH)m.postScale(-1,1); if(flipV)m.postScale(1,-1); if(rot!=0)m.postRotate(rot);
            bmp=Bitmap.createBitmap(bmp,0,0,bmp.getWidth(),bmp.getHeight(),m,true);}
        return bmp;
    }
    private Bitmap scale(Bitmap b,int max){
        int m=Math.max(b.getWidth(),b.getHeight()); if(m<=max)return b;
        float r=(float)max/m; return Bitmap.createScaledBitmap(b,Math.round(b.getWidth()*r),Math.round(b.getHeight()*r),true);
    }
    private void persist(){getSharedPreferences("grain",MODE_PRIVATE).edit().putInt("size",grainSize).putInt("amount",slider.getValue()).apply();}
    private void scheduleRender(){persist();
        if(pending!=null)ui.removeCallbacks(pending);
        pending=this::renderNow; ui.postDelayed(pending,40);
    }
    private void renderNow(){
        Bitmap src=previewSrc; if(src==null)return;
        int amt=slider.getValue(),gs=grainSize,gen=renderGen.incrementAndGet(); long sd=seed;
        exec.execute(()->{
            int w=src.getWidth(),h=src.getHeight(); int[] px=new int[w*h];
            src.getPixels(px,0,w,0,0,w,h);
            int[] out=GrainEngine.apply(px,w,amt,sd,gs);
            Bitmap bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); bmp.setPixels(out,0,w,0,0,w,h);
            ui.post(()->{if(gen==renderGen.get()){rendered=bmp;image.setImageBitmap(bmp);}});
        });
    }
    private Bitmap fullRender() throws IOException {
        Bitmap src=pickedUri!=null?decodeUri(pickedUri,4096):original; int w=src.getWidth(),h=src.getHeight(); int[] px=new int[w*h];
        src.getPixels(px,0,w,0,0,w,h);
        int[] out=GrainEngine.apply(px,w,slider.getValue(),seed,grainSize);
        Bitmap bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); bmp.setPixels(out,0,w,0,0,w,h); return bmp;
    }
    private void save(boolean share){
        if(original==null||isSample){toast("Pick a photo first");pick();return;}
        if(Build.VERSION.SDK_INT<29 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            pendingShare=share;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},PERM);
            return;
        }
        toast(share?"Preparing share...":"Saving...");
        exec.execute(()->{try{
            Bitmap bmp=fullRender();
            String name="grain-"+System.currentTimeMillis()+".jpg";
            Uri uri;
            if(Build.VERSION.SDK_INT>=29){
                ContentValues v=new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME,name);
                v.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
                v.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/Grain");
                uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
                if(uri==null)throw new IOException("insert");
                try(OutputStream out=getContentResolver().openOutputStream(uri)){bmp.compress(Bitmap.CompressFormat.JPEG,95,out);}
            }else{
                File dir=new File(android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_PICTURES),"Grain");
                if(!dir.exists()&&!dir.mkdirs())throw new IOException("mkdir");
                File f=new File(dir,name);
                try(OutputStream out=new FileOutputStream(f)){bmp.compress(Bitmap.CompressFormat.JPEG,95,out);}
                ContentValues v=new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME,name);
                v.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
                v.put(MediaStore.Images.Media.DATA,f.getAbsolutePath());
                uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
                if(uri==null){MediaScannerConnection.scanFile(this,new String[]{f.getAbsolutePath()},new String[]{"image/jpeg"},null);
                    if(share)throw new IOException("insert");
                    uri=Uri.parse("content://media/external/images/media");}
            }
            Uri outUri=uri;
            ui.post(()->{haptic();
                if(share){Intent i=new Intent(Intent.ACTION_SEND);i.setType("image/jpeg");
                    i.putExtra(Intent.EXTRA_STREAM,outUri);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i,"Share grain photo"));}
                else toast("Saved to Pictures/Grain");});
        }catch(Exception e){ui.post(()->toast(share?"Share failed":"Save failed"));}});
    }
    public void onRequestPermissionsResult(int req,String[] perms,int[] res){
        super.onRequestPermissionsResult(req,perms,res);
        if(req==PERM){
            if(res.length>0&&res[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)save(pendingShare);
            else toast("Storage permission needed to save");
        }
    }
    private GradientDrawable round(int color,int radiusDp){
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radiusDp)); return d;
    }
    private TextView text(String t,float size,int color,boolean bold){
        TextView v=new TextView(this); v.setText(t); v.setTextSize(size); v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD); return v;
    }
    private void haptic(){slider.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}
    private void toast(String m){Toast.makeText(this,m,Toast.LENGTH_SHORT).show();}
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    protected void onDestroy(){exec.shutdownNow();super.onDestroy();}

    /** Big, smooth custom slider: 36dp thumb, thick rounded track, tick haptics. */
    class GrainSlider extends View {
        interface Listener{void onValue(int v,boolean fromUser);}
        Listener listener; private int value=35,lastTick=35; private boolean dragging;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        GrainSlider(Context c){super(c);setContentDescription("Grain intensity slider");
            setFocusable(true); setFocusableInTouchMode(true);}
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.SeekBar");
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,0,100,value));
        }
        public boolean performAccessibilityAction(int action,Bundle args){
            int v=value;
            if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)v=Math.min(100,value+5);
            else if(action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)v=Math.max(0,value-5);
            else if(action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()&&args!=null)
                v=Math.round(args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,value));
            else return super.performAccessibilityAction(action,args);
            v=Math.max(0,Math.min(100,v));
            if(v!=value){value=v;invalidate();if(listener!=null)listener.onValue(v,true);
                sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);}
            return true;
        }
        public boolean onKeyDown(int key,KeyEvent e){
            int d=key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_DPAD_UP?5
                 :key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_DOWN?-5:0;
            if(d==0)return super.onKeyDown(key,e);
            int v=Math.max(0,Math.min(100,value+d));
            if(v!=value){value=v;invalidate();if(listener!=null)listener.onValue(v,true);}
            return true;
        }
        int getValue(){return value;}
        void setValue(int v){value=Math.max(0,Math.min(100,v));invalidate();}
        protected void onDraw(Canvas c){
            float pad=dp(22),w=getWidth()-pad*2,cy=getHeight()/2f,x=pad+w*value/100f;
            paint.setColor(CARD2); c.drawRoundRect(pad,cy-dp(7),pad+w,cy+dp(7),dp(7),dp(7),paint);
            paint.setColor(AMBER); if(x>pad)c.drawRoundRect(pad,cy-dp(7),x,cy+dp(7),dp(7),dp(7),paint);
            paint.setColor(Color.argb(70,245,197,24)); c.drawCircle(x,cy,dp(dragging?26:22),paint);
            paint.setColor(AMBER); c.drawCircle(x,cy,dp(dragging?19:17),paint);
            paint.setColor(Color.BLACK); c.drawCircle(x,cy,dp(5),paint);
        }
        private long lastTap;
        public boolean onTouchEvent(MotionEvent e){
            if(e.getAction()==MotionEvent.ACTION_DOWN){long now=System.currentTimeMillis();
                if(now-lastTap<300){animateSlider(35);lastTap=0;return true;} lastTap=now;}
            float pad=dp(22),w=getWidth()-pad*2;
            switch(e.getAction()){
                case MotionEvent.ACTION_DOWN:
                    dragging=true; getParent().requestDisallowInterceptTouchEvent(true);
                case MotionEvent.ACTION_MOVE:
                    int v=Math.round(Math.max(0,Math.min(1,(e.getX()-pad)/w))*100);
                    if(v!=value){value=v;invalidate();if(listener!=null)listener.onValue(v,true);
                        if(Math.abs(v-lastTick)>=10){lastTick=v;performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}}
                    return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    dragging=false;invalidate();performClick();return true;
            } return super.onTouchEvent(e);
        }
        public boolean performClick(){super.performClick();return true;}
    }
}
