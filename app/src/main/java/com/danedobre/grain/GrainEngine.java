package com.danedobre.grain;
import java.util.Random;
public final class GrainEngine {
    private GrainEngine() {}
    public static int[] apply(int[] pixels, int amount, long seed) { return apply(pixels, 0, amount, seed, 1); }
    public static int[] apply(int[] pixels, int width, int amount, long seed, int grainSize) {
        int a = Math.max(0, Math.min(100, amount));
        int[] out = new int[pixels.length];
        if (a == 0) { System.arraycopy(pixels,0,out,0,pixels.length); return out; }
        Random rnd = new Random(seed);
        double strength = a * 1.6;
        int size = Math.max(1, grainSize);
        int w = width > 0 ? width : pixels.length;
        int bw = (w + size - 1) / size;
        int bh = ((pixels.length / Math.max(1,w)) + size - 1) / size + 1;
        double[] noise = new double[bw * bh];
        for (int i=0;i<noise.length;i++) noise[i]=((rnd.nextFloat()+rnd.nextFloat()+rnd.nextFloat())/3.0-0.5)*2*strength;
        for (int i=0;i<pixels.length;i++) {
            int p=pixels[i];
            int bx=(i%w)/size, by=(i/w)/size;
            double lum=(0.299*((p>>16)&255)+0.587*((p>>8)&255)+0.114*(p&255))/255.0;
            double protect=1.0-0.6*lum*lum; // film-like: grain lives in shadows/mids, highlights protected
            double n=noise[Math.min(noise.length-1, by*bw+bx)]*protect;
            int r=clamp(((p>>16)&255)+n), g=clamp(((p>>8)&255)+n), b=clamp((p&255)+n);
            out[i]=(p&0xFF000000)|(r<<16)|(g<<8)|b;
        }
        return out;
    }
    private static int clamp(double v){ return Math.max(0,Math.min(255,(int)Math.round(v))); }
}
