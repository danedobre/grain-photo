package com.danedobre.grain;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;

public class MainActivity extends Activity {
    private ImageView image; private SeekBar slider; private TextView label, empty;
    private Bitmap original, rendered; private long seed = 42L; private int grainSize = 2; private Button[] sizeButtons = new Button[3];
    private static final int PICK = 1;

    protected void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(17,17,17));
        root.setPadding(dp(20), dp(28), dp(20), dp(20));
        TextView title = text("GRAIN", 30, Color.WHITE); title.setTypeface(Typeface.DEFAULT_BOLD); title.setLetterSpacing(0.18f);
        root.addView(title);
        TextView sub = text("One photo. One slider. Film grain.", 15, Color.rgb(170,170,170));
        sub.setPadding(0, dp(4), 0, dp(18)); root.addView(sub);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.rgb(28,28,28));
        frame.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        image = new ImageView(this); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));
        empty = text("Tap Pick a photo\nto get started", 18, Color.rgb(150,150,150));
        empty.setGravity(Gravity.CENTER); empty.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));
        frame.addView(image); frame.addView(empty); root.addView(frame);

        label = text("Grain  35", 16, Color.WHITE); label.setPadding(0, dp(18), 0, dp(2)); root.addView(label);
        slider = new SeekBar(this); slider.setMax(100); slider.setProgress(35);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) { label.setText("Grain  " + p); if (fromUser) render(); }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        root.addView(slider);
        LinearLayout ends = new LinearLayout(this); ends.setPadding(0,0,0,dp(14));
        TextView a = text("A little", 14, Color.GRAY); a.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
        ends.addView(a); ends.addView(text("A lot", 14, Color.GRAY)); root.addView(ends);

        LinearLayout sizes = new LinearLayout(this); sizes.setPadding(0,0,0,dp(10));
        String[] names={"Fine","Medium","Coarse"}; int[] vals={1,2,4};
        for (int i=0;i<3;i++) { final int idx=i;
            sizeButtons[i]=button(names[i], i==1, v->{ grainSize=vals[idx]; updateSizes(); render(); });
            sizes.addView(sizeButtons[i]);
        }
        root.addView(sizes);
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Pick a photo", true, v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("image/*");
            startActivityForResult(Intent.createChooser(i, "Pick a photo"), PICK);
        }));
        row.addView(button("Shuffle", false, v -> { seed = System.nanoTime(); render(); }));
        row.addView(button("Save", false, v -> save(false)));
        row.addView(button("Share", false, v -> save(true)));
        root.addView(row);
        setContentView(root);
        demo();
    }

    private TextView text(String t, float size, int color) {
        TextView v = new TextView(this); v.setText(t); v.setTextSize(size); v.setTextColor(color); return v;
    }
    private Button button(String t, boolean primary, View.OnClickListener click) {
        Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(primary ? Color.BLACK : Color.WHITE);
        b.setBackgroundColor(primary ? Color.rgb(245,197,24) : Color.rgb(42,42,42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(54), 1f);
        lp.setMargins(dp(3),0,dp(3),0); b.setLayoutParams(lp); b.setOnClickListener(click); return b;
    }
    private void demo() {
        Bitmap b = Bitmap.createBitmap(900, 1100, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0,0,0,1100, Color.rgb(245,197,24), Color.rgb(180,60,40), Shader.TileMode.CLAMP));
        c.drawRect(0,0,900,1100,p); p.setShader(null);
        p.setColor(Color.rgb(30,30,40)); c.drawCircle(650,300,150,p);
        p.setColor(Color.rgb(20,20,25));
        Path path = new Path(); path.moveTo(0,1100); path.lineTo(0,760); path.lineTo(300,520);
        path.lineTo(520,760); path.lineTo(720,560); path.lineTo(900,780); path.lineTo(900,1100); path.close();
        c.drawPath(path,p);
        original = b; empty.setVisibility(View.GONE); render();
    }
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req,res,data);
        if (req==PICK && res==RESULT_OK && data!=null && data.getData()!=null) load(data.getData());
    }
    private void load(Uri uri) {
        new Thread(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                Bitmap bmp = BitmapFactory.decodeStream(in);
                if (bmp==null) throw new IOException("decode");
                Bitmap scaled = scale(bmp, 1600);
                runOnUiThread(() -> { original=scaled; empty.setVisibility(View.GONE); render(); });
            } catch (Exception e) { runOnUiThread(() -> toast("Could not open that photo")); }
        }).start();
    }
    private Bitmap scale(Bitmap b, int max) {
        int m = Math.max(b.getWidth(), b.getHeight()); if (m<=max) return b;
        float r = (float)max/m;
        return Bitmap.createScaledBitmap(b, (int)(b.getWidth()*r), (int)(b.getHeight()*r), true);
    }
    private void render() {
        Bitmap src = original; if (src==null) return;
        int amount = slider.getProgress(); long sd = seed; final int gs = grainSize;
        new Thread(() -> {
            int[] px = new int[src.getWidth()*src.getHeight()];
            src.getPixels(px,0,src.getWidth(),0,0,src.getWidth(),src.getHeight());
            int[] out = GrainEngine.apply(px, src.getWidth(), amount, sd, gs);
            Bitmap bmp = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
            bmp.setPixels(out,0,src.getWidth(),0,0,src.getWidth(),src.getHeight());
            runOnUiThread(() -> { if (slider.getProgress()==amount) { rendered=bmp; image.setImageBitmap(bmp); } });
        }).start();
    }
    private void save(boolean share) {
        Bitmap bmp = rendered; if (bmp==null) { toast("Pick a photo first"); return; }
        new Thread(() -> {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, "grain-" + System.currentTimeMillis() + ".jpg");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Grain");
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri==null) throw new IOException("insert");
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    bmp.compress(Bitmap.CompressFormat.JPEG, 95, out);
                }
                runOnUiThread(() -> {
                    if (share) {
                        Intent i = new Intent(Intent.ACTION_SEND); i.setType("image/jpeg");
                        i.putExtra(Intent.EXTRA_STREAM, uri); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(i, "Share grain photo"));
                    } else toast("Saved to Pictures/Grain");
                });
            } catch (Exception e) { runOnUiThread(() -> toast(share ? "Share failed" : "Save failed")); }
        }).start();
    }
    private void updateSizes(){ String[] n={"Fine","Medium","Coarse"}; int[] v={1,2,4};
        for(int i=0;i<3;i++){ boolean sel=grainSize==v[i];
            sizeButtons[i].setBackgroundColor(sel?Color.rgb(245,197,24):Color.rgb(42,42,42));
            sizeButtons[i].setTextColor(sel?Color.BLACK:Color.WHITE); } }
    private void toast(String m) { Toast.makeText(this,m,Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return (int)(v*getResources().getDisplayMetrics().density); }
}
