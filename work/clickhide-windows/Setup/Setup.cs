using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Windows;
using System.Windows.Controls;
using ClickHide;

internal static class SetupEntry
{
    [STAThread]static int Main(string[] args)
    {
        if(args.SequenceEqual(new[]{"--verify-only"}))return VerifyPackage();
        if(args.Length>0)return 2;
        Application app=new();Preferences preferences=new();Palette p=new(preferences);Window window=new(){Title="Установка Click",Width=540,Height=440,ResizeMode=ResizeMode.NoResize,WindowStartupLocation=WindowStartupLocation.CenterScreen,Background=p.Bg,Foreground=p.Text,FontFamily=new("Segoe UI"),Icon=U.Logo(32).Source};
        p.Install(window);StackPanel body=new(){Margin=new Thickness(28)};body.Children.Add(U.Logo(56));body.Children.Add(U.Text(Product.DisplayName+" "+Product.Version,27,p.Text,true));U.Gap(body,16);
        TextBlock status=U.Text("Установка для текущего пользователя Windows. Подписки, настройки и HWID сохранятся. Ярлык в меню «Пуск» создаётся автоматически.",15,p.Muted);body.Children.Add(status);U.Gap(body,16);
        CheckBox desktop=new(){Content="Создать ярлык на рабочем столе",IsChecked=false};body.Children.Add(desktop);U.Gap(body,16);
        Button? install=null;install=U.Button("Установить Click",async()=>
        {
            install!.IsEnabled=false;string? temporary=null;
            try
            {
                string mutexName=@"Local\ClickHide.Desktop."+Product.Id.Replace("-","");
                using Mutex mutex=new(false,mutexName);bool available;try{available=mutex.WaitOne(0);}catch(AbandonedMutexException){available=true;}
                if(!available)throw new IOException("Сначала закройте работающий Click: значок в трее → Выход. Затем нажмите «Установить» ещё раз.");
                try
                {
                    status.Text="Проверяем подпись и устанавливаем…";
                    using Stream manifest=Assembly.GetExecutingAssembly().GetManifestResourceStream("ClickHide.Setup.manifest")!;using StreamReader reader=new(manifest);Release release=Updates.Verify(reader.ReadToEnd());
                    bool wantDesktop=desktop.IsChecked==true;
                    temporary=Path.Combine(Path.GetTempPath(),"ClickHide-setup-"+Guid.NewGuid().ToString("N"));Directory.CreateDirectory(temporary);string zip=Path.Combine(temporary,"package.zip");
                    using(Stream input=Assembly.GetExecutingAssembly().GetManifestResourceStream("ClickHide.Setup.zip")!)using(FileStream output=File.Create(zip))await input.CopyToAsync(output);
                    string executable=await Task.Run(()=>Installer.Install(zip,release,Installer.Home));
                    string previousShortcut=File.Exists(Shortcuts.StartPath)?Shortcuts.StartPath:Shortcuts.LegacyStartPath;
                    string previous=File.Exists(previousShortcut)?Shortcuts.Target(previousShortcut):"";
                    Installer.RepairLinks(executable,wantDesktop,previous);
                    if(wantDesktop){Store store=new();store.State.Preferences.DesktopShortcut=true;store.Save();}
                    status.Text="Установлено. Click доступен в меню «Пуск».";
                    // Release the single-instance gate before launching the installed version.
                    mutex.ReleaseMutex();available=false;
                    Process.Start(new ProcessStartInfo(executable){UseShellExecute=true,WorkingDirectory=Path.GetDirectoryName(executable)})?.Dispose();window.Close();
                }
                finally{if(available)mutex.ReleaseMutex();}
            }
            catch(Exception error){status.Text=NativeSession.Redact(error.Message);install.IsEnabled=true;}
            finally{if(temporary!=null&&Directory.Exists(temporary))Directory.Delete(temporary,true);}
        },p,true);body.Children.Add(install);window.Content=body;return app.Run(window);
    }
    static int VerifyPackage()
    {
        string temporary=Path.Combine(Path.GetTempPath(),"ClickHide-setup-test-"+Guid.NewGuid().ToString("N"));
        try
        {
            Directory.CreateDirectory(temporary);using Stream manifest=Assembly.GetExecutingAssembly().GetManifestResourceStream("ClickHide.Setup.manifest")!;using StreamReader reader=new(manifest);Release release=Updates.Verify(reader.ReadToEnd());
            string zip=Path.Combine(temporary,"package.zip");using(Stream input=Assembly.GetExecutingAssembly().GetManifestResourceStream("ClickHide.Setup.zip")!)using(FileStream output=File.Create(zip))input.CopyTo(output);
            string executable=Installer.Install(zip,release,Path.Combine(temporary,"Programs"));
            if(FileVersionInfo.GetVersionInfo(executable).ProductVersion?.Split('+')[0]!=release.Version)throw new IOException("Версия EXE не совпала с подписанным выпуском");
            string shortcut=Path.Combine(temporary,"ClickHide-test.lnk");Shortcuts.Write(shortcut,executable,Path.GetDirectoryName(executable)!);
            if(Shortcuts.Target(shortcut)!=executable)throw new IOException("Неверный ярлык установщика");
            Directory.CreateDirectory(Product.Data);File.WriteAllText(Path.Combine(Product.Data,"setup-check.log"),"PASS embedded signature, package hash, extraction, EXE version, Start-menu shortcut target. No user installation or profile was changed.");return 0;
        }
        catch(Exception error){Directory.CreateDirectory(Product.Data);File.WriteAllText(Path.Combine(Product.Data,"setup-check.log"),NativeSession.Redact(error.ToString()));return 1;}
        finally{if(Directory.Exists(temporary))Directory.Delete(temporary,true);}
    }
}
