package pass.local;

import android.graphics.*;
import android.hardware.Camera;
import android.view.*;
import android.content.*;
import android.net.Uri;
import com.google.zxing.*;
import java.util.function.Consumer;

final class Scan extends TextureView implements TextureView.SurfaceTextureListener {
    Camera camera;
    final Consumer<String> result;
    Scan(Context context,Consumer<String> result){
        super(context);this.result=result;setSurfaceTextureListener(this);
    }
    public void onSurfaceTextureAvailable(SurfaceTexture texture,int width,int height){
        try{
            camera=Camera.open();
            Camera.Parameters p=camera.getParameters();
            if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            p.setPreviewFormat(ImageFormat.NV21);
            camera.setParameters(p);
            Camera.CameraInfo info=new Camera.CameraInfo();Camera.getCameraInfo(0,info);
            camera.setDisplayOrientation((info.orientation+360-getDisplay().getRotation()*90)%360);
            camera.setPreviewTexture(texture);camera.startPreview();frame();
        }catch(Exception e){close();result.accept(null);}
    }
    void frame(){
        if(camera==null)return;
        camera.setOneShotPreviewCallback((bytes,c)->{
            if(camera!=c)return;
            Camera.Size size=c.getParameters().getPreviewSize();
            new Thread(()->{
                try{
                    String value=Otp.read(new PlanarYUVLuminanceSource(bytes,size.width,size.height,0,0,size.width,size.height,false));
                    post(()->{if(camera==c){close();result.accept(value);}});
                }catch(Exception e){postDelayed(()->{if(camera==c)frame();},140);}
            }).start();
        });
    }
    void close(){
        Camera old=camera;camera=null;
        if(old!=null){try{old.stopPreview();}catch(Exception ignored){}old.release();}
    }
    public boolean onSurfaceTextureDestroyed(SurfaceTexture t){close();return true;}
    public void onSurfaceTextureUpdated(SurfaceTexture t){}
    public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){}
    static String photo(ContentResolver resolver,Uri uri)throws Exception{
        Bitmap bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri),(decoder,info,src)->{
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int max=Math.max(info.getSize().getWidth(),info.getSize().getHeight());
            decoder.setTargetSampleSize(Math.max(1,(max+2047)/2048));
        });
        int w=bitmap.getWidth(),h=bitmap.getHeight();int[] data=new int[w*h];
        bitmap.getPixels(data,0,w,0,0,w,h);bitmap.recycle();
        return Otp.read(new RGBLuminanceSource(w,h,data));
    }
}
