package app.aster.vpn;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import java.io.*;
import java.util.*;

final class QrDecoder {
    private static String read(LuminanceSource source)throws Exception{Map<DecodeHintType,Object> hints=new EnumMap<>(DecodeHintType.class);hints.put(DecodeHintType.POSSIBLE_FORMATS,Collections.singletonList(BarcodeFormat.QR_CODE));hints.put(DecodeHintType.TRY_HARDER,true);hints.put(DecodeHintType.CHARACTER_SET,"UTF-8");MultiFormatReader reader=new MultiFormatReader();try{return reader.decode(new BinaryBitmap(new HybridBinarizer(source)),hints).getText();}catch(NotFoundException first){return reader.decode(new BinaryBitmap(new HybridBinarizer(source.invert())),hints).getText();}finally{reader.reset();}}
    static String bitmap(Bitmap bitmap)throws Exception{int w=bitmap.getWidth(),h=bitmap.getHeight();if(w<=0||h<=0||(long)w*h>5000000)throw new IOException("Изображение слишком большое");int[] pixels=new int[w*h];bitmap.getPixels(pixels,0,w,0,0,w,h);return read(new RGBLuminanceSource(w,h,pixels));}
    static String frame(byte[] bytes,int width,int height)throws Exception{return read(new PlanarYUVLuminanceSource(bytes,width,height,0,0,width,height,false));}
    static String image(Context c,Uri uri)throws Exception{if(uri==null||!"content".equals(uri.getScheme()))throw new IOException("Выберите изображение через галерею");BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;try(InputStream in=c.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,bounds);}if(bounds.outWidth<1||bounds.outHeight<1||(long)bounds.outWidth*bounds.outHeight>120000000)throw new IOException("Не удалось прочитать изображение");BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=1;while(bounds.outWidth/options.inSampleSize>1800||bounds.outHeight/options.inSampleSize>1800)options.inSampleSize*=2;options.inPreferredConfig=Bitmap.Config.ARGB_8888;Bitmap bitmap;try(InputStream in=c.getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,options);}if(bitmap==null)throw new IOException("Не удалось прочитать изображение");try{return bitmap(bitmap);}finally{bitmap.recycle();}}
}
