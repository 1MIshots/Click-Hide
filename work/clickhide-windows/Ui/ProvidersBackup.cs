using System;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using Microsoft.Win32;
namespace ClickHide;
internal sealed partial class MainWindow
{
    private Timer? reminderTimer;
    private void NotifyProvider(string title,string message){if(!preview&&!closed&&tray!=null){tray.BalloonTipTitle=title;tray.BalloonTipText=message;tray.ShowBalloonTip(8000);}}
    private void CheckReminders(){
        reminderTimer?.Dispose();reminderTimer=null;if(preview||closed||!store.State.Preferences.SubscriptionReminders)return;DateTimeOffset now=DateTimeOffset.UtcNow;long next=long.MaxValue;bool changed=false;
        foreach(Subscription sub in store.State.Subscriptions){store.State.ReminderExpiries.TryGetValue(sub.Id,out long seen);if(AppRules.Due(sub.Expires,seen,now)){NotifyProvider("Подписка заканчивается · "+SubscriptionLabels.Id(sub),"До "+DateTimeOffset.FromUnixTimeSeconds(sub.Expires).ToLocalTime().ToString("dd.MM.yyyy HH:mm")+". Осталось не более 3 дней.");store.State.ReminderExpiries[sub.Id]=sub.Expires;changed=true;}
            else if(sub.Expires>now.ToUnixTimeSeconds()+3*86400&&sub.Expires<253402300799&&sub.Expires!=seen)next=Math.Min(next,sub.Expires-3*86400);}
        if(changed)store.Save();if(next!=long.MaxValue){TimeSpan delay=DateTimeOffset.FromUnixTimeSeconds(next)-now;if(delay<TimeSpan.FromSeconds(1))delay=TimeSpan.FromSeconds(1);if(delay>TimeSpan.FromDays(7))delay=TimeSpan.FromDays(7);reminderTimer=new(_=>Dispatcher.BeginInvoke(()=>{if(!closed)CheckReminders();}),null,delay,Timeout.InfiniteTimeSpan);}
    }
    private void BackupDialog()=>BackupPage("");
    private void BackupPage(string incoming){
        Sheet sheet=new(this,p,"Резервное копирование");sheet.Paragraph("Создать зашифрованную копию Windows: провайдеры, серверы и настройки. Для восстановления потребуется пароль.");
        sheet.Body.Children.Add(U.Text("Пароль · минимум 8 символов",13,p.Text));PasswordBox password=new(){MinHeight=34,Margin=new(0,4,0,12)};System.Windows.Automation.AutomationProperties.SetName(password,"Пароль резервной копии");sheet.Body.Children.Add(password);
        CheckBox data=new(){Content="Провайдеры и серверы",Foreground=p.Text,IsChecked=true,Margin=new(0,6,0,6)},settings=new(){Content="Настройки и правила программ",Foreground=p.Text,IsChecked=true,Margin=new(0,6,0,6)};StackPanel options=U.Stack(data,settings);Expander advanced=new(){Header="Дополнительные параметры",Foreground=p.Text,Content=options,Margin=new(0,6,0,10)};sheet.Body.Children.Add(advanced);
        byte[] Export()=>PortableBackup.Export(store.State,password.Password,data.IsChecked==true,settings.IsChecked==true);
        sheet.Body.Children.Add(U.Button("Экспортировать в файл",()=>Perform(async()=>{var file=new SaveFileDialog{FileName="ClickHide-Windows.chbak",Filter="Копия Windows|*.chbak"};if(password.Password.Length<8)throw new Exception("Пароль — минимум 8 символов");if(file.ShowDialog(this)==true){Store.Atomic(file.FileName,Export());Hint("Зашифрованная копия сохранена");}await Task.CompletedTask;}),p,true));
        sheet.Body.Children.Add(U.Button("Копировать зашифрованную ссылку",()=>Perform(async()=>{Clipboard.SetText(PortableBackup.Link(Export()));Hint("Ссылка копии Windows скопирована");await Task.CompletedTask;}),p));
        sheet.Body.Children.Add(U.Button("Показать QR",()=>Perform(async()=>{BackupQr(PortableBackup.Frames(Export()));await Task.CompletedTask;}),p));
        sheet.Body.Children.Add(U.Text("Восстановить",19,p.Text,true));sheet.Paragraph("Перед применением будет показан состав копии. HWID текущей Windows сохраняется. Копии Android имеют отдельный формат.");
        void Inspect(byte[] bytes){if(vpn.Running||vpn.Busy)throw new Exception("Сначала отключите VPN");var doc=PortableBackup.Inspect(bytes,password.Password);Confirm("Восстановить копию", $"Провайдеры и серверы: {(doc.Servers?doc.State.Subscriptions.Count+" подписок, "+doc.State.Nodes.Count+" серверов":"сохранить текущие")}. Настройки: {(doc.Settings?"восстановить":"сохранить текущие")}.","Восстановить",()=>{PortableBackup.Apply(store,doc);pingResults.Clear();RenderFrame();PlanRefresh();Hint("Копия восстановлена");return Task.CompletedTask;});}
        sheet.Body.Children.Add(U.Button("Выбрать файл",()=>Perform(async()=>{OpenFileDialog file=new(){Filter="Копия Windows|*.chbak"};if(file.ShowDialog(this)==true){if(new FileInfo(file.FileName).Length>8*1024*1024)throw new Exception("Копия больше 8 МБ");Inspect(File.ReadAllBytes(file.FileName));}await Task.CompletedTask;}),p));
        sheet.Body.Children.Add(U.Text("Ссылка резервной копии Windows",13,p.Text));TextBox link=U.Field(incoming,true);link.MaxLength=100000;sheet.Body.Children.Add(link);sheet.Body.Children.Add(U.Button("Вставить ссылку",()=>link.Text=Clipboard.GetText(),p));sheet.Body.Children.Add(U.Button("Проверить и восстановить ссылку",()=>Perform(async()=>{Inspect(PortableBackup.Decode(link.Text.Trim()));await Task.CompletedTask;}),p));
        sheet.Body.Children.Add(U.Button("Восстановить QR из изображений",()=>Perform(async()=>{OpenFileDialog files=new(){Filter="QR изображения|*.png;*.jpg;*.jpeg;*.bmp",Multiselect=true};if(files.ShowDialog(this)==true){if(files.FileNames.Length>150)throw new Exception("Слишком много QR");string[] frames=await Task.Run(()=>files.FileNames.Select(ReadQr).ToArray());Inspect(PortableBackup.Decode(PortableBackup.Collect(frames)));}}),p));sheet.ShowDialog();
    }
    private void BackupQr(System.Collections.Generic.List<string> frames){
        Sheet sheet=new(this,p,"QR резервной копии Windows");System.Windows.Controls.Image image=new(){Width=300,Height=300};RenderOptions.SetBitmapScalingMode(image,BitmapScalingMode.NearestNeighbor);sheet.Body.Children.Add(image);TextBlock status=U.Text("",13,p.Text);sheet.Body.Children.Add(status);int index=0;void Render(){image.Source=Image(QrBytes(frames[index]));status.Text=$"QR {index+1} из {frames.Count}";}Render();
        sheet.Body.Children.Add(U.Button("Предыдущий QR",()=>{if(index>0){index--;Render();}},p));sheet.Body.Children.Add(U.Button("Следующий QR",()=>{if(index+1<frames.Count){index++;Render();}},p));sheet.Body.Children.Add(U.Button("Сохранить этот QR",()=>{SaveFileDialog file=new(){FileName=$"ClickHide-backup-{index+1}.png",Filter="Изображение|*.png"};if(file.ShowDialog(this)==true)File.WriteAllBytes(file.FileName,QrBytes(frames[index]));},p));sheet.Paragraph("На другом ПК выберите изображения всех частей QR, затем введите пароль копии. Данные не загружаются на сервер.");sheet.ShowDialog();
    }
}
