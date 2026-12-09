using System;
using System.IO;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using QRCoder;
using ZXing;
using ZXing.Common;

namespace ClickHide;
internal sealed partial class MainWindow
{
    private static byte[] QrBytes(string value){using QRCodeGenerator generator=new();using QRCodeData data=generator.CreateQrCode(value,QRCodeGenerator.ECCLevel.Q);using PngByteQRCode png=new(data);return png.GetGraphic(8);}
    private static BitmapImage Image(byte[] data){BitmapImage bitmap=new();bitmap.BeginInit();bitmap.CacheOption=BitmapCacheOption.OnLoad;bitmap.StreamSource=new MemoryStream(data);bitmap.EndInit();bitmap.Freeze();return bitmap;}
    private void CopySubscriptionLink(string id)
    {
        var current=store.State.Subscriptions.Find(sub=>sub.Id==id);
        if(current==null){Hint("Подписка недоступна",true);return;}
        try
        {
            Parser.Https(current.Url);
            Clipboard.SetText(current.Url);
            Hint("Ссылка подписки скопирована");
        }
        catch(Exception){Hint("Не удалось скопировать ссылку подписки",true);}
    }
    private void Share(Subscription sub){Sheet sheet=new(this,p,"Поделиться подпиской");sheet.Paragraph("Эта ссылка даёт доступ к подписке. Передавайте её только тем, кому доверяете.");System.Windows.Controls.Image code=new(){Source=Image(QrBytes(sub.Url)),Width=280,Height=280,Margin=new Thickness(0,5,0,15)};RenderOptions.SetBitmapScalingMode(code,BitmapScalingMode.NearestNeighbor);sheet.Body.Children.Add(code);TextBox url=U.Field(sub.Url);url.IsReadOnly=true;sheet.Body.Children.Add(url);sheet.Primary("Копировать ссылку",()=>CopySubscriptionLink(sub.Id));sheet.Body.Children.Add(U.Button("Сохранить QR",()=>{Microsoft.Win32.SaveFileDialog file=new(){FileName="ClickHide-QR.png",Filter="QR-код|*.png"};if(file.ShowDialog(this)==true)File.WriteAllBytes(file.FileName,QrBytes(sub.Url));},p));sheet.ShowDialog();}
    private void QrImport(){Microsoft.Win32.OpenFileDialog file=new(){Filter="QR-код из изображения|*.png;*.jpg;*.jpeg;*.bmp;*.gif"};if(file.ShowDialog(this)!=true)return;Perform(async()=>{if(new FileInfo(file.FileName).Length>16*1024*1024)throw new Exception("Изображение больше 16 МБ");string value=await Task.Run(()=>ReadQr(file.FileName));ImportDialog(value);});}
    internal static string ReadQr(string file){using FileStream stream=File.OpenRead(file);BitmapDecoder decoder=BitmapDecoder.Create(stream,BitmapCreateOptions.DelayCreation,BitmapCacheOption.None);BitmapSource frame=decoder.Frames[0];if((long)frame.PixelWidth*frame.PixelHeight>30000000)throw new Exception("Изображение слишком большое");FormatConvertedBitmap converted=new(frame,PixelFormats.Bgra32,null,0);byte[] pixels=new byte[converted.PixelWidth*converted.PixelHeight*4];converted.CopyPixels(pixels,converted.PixelWidth*4,0);BarcodeReaderGeneric reader=new(){AutoRotate=true,Options=new DecodingOptions{TryHarder=true,PossibleFormats=new[]{BarcodeFormat.QR_CODE}}};Result result=reader.Decode(new RGBLuminanceSource(pixels,converted.PixelWidth,converted.PixelHeight,RGBLuminanceSource.BitmapFormat.BGRA32));return result?.Text??throw new Exception("QR-код не найден");}
}
