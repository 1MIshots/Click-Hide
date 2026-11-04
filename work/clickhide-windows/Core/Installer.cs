using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Security.AccessControl;
using System.Security.Cryptography;
using System.Security.Principal;
using System.Text.Json;
using System.Threading.Tasks;
using Microsoft.Win32;

namespace ClickHide;
internal sealed class InstallPlan
{
    public int Parent{get;set;}public long ParentStarted{get;set;}public string ParentPath{get;set;}="";
    public bool Desktop{get;set;}
}
internal static class Installer
{
    public static string Jobs=>Path.Combine(Product.Data,"updates","jobs");
    public static string Home=>Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Programs","ClickHide");
    internal static void NoLinks(string path)
    {
        for(DirectoryInfo? d=new(Path.GetFullPath(path));d!=null;d=d.Parent)
            if(d.Exists&&(d.Attributes&FileAttributes.ReparsePoint)!=0)throw new IOException("Путь установки содержит ссылку или junction");
    }
    private static void PrivateDirectory(string path)
    {
        NoLinks(path);DirectorySecurity security=new();security.SetAccessRuleProtection(true,false);
        var inheritance=InheritanceFlags.ContainerInherit|InheritanceFlags.ObjectInherit;
        security.AddAccessRule(new(WindowsIdentity.GetCurrent().User!,FileSystemRights.FullControl,inheritance,PropagationFlags.None,AccessControlType.Allow));
        security.AddAccessRule(new(new SecurityIdentifier(WellKnownSidType.LocalSystemSid,null),FileSystemRights.FullControl,inheritance,PropagationFlags.None,AccessControlType.Allow));
        DirectoryInfo info=new(path);info.Create(security);info.SetAccessControl(security);
    }
    public static string Prepare(string archive,Release release,bool desktop)
    {
        if(release.SignedManifest.Length==0)throw new IOException("Нет подписанного манифеста обновления");
        string folder=Path.Combine(Jobs,Guid.NewGuid().ToString("N"));PrivateDirectory(folder);
        try
        {
            File.Copy(archive,Path.Combine(folder,"package.zip"));File.WriteAllText(Path.Combine(folder,"manifest.json"),release.SignedManifest);
            using Process parent=Process.GetCurrentProcess();InstallPlan plan=new(){Parent=parent.Id,ParentStarted=parent.StartTime.ToUniversalTime().Ticks,ParentPath=Product.Exe,Desktop=desktop};
            File.WriteAllText(Path.Combine(folder,"plan.json"),JsonSerializer.Serialize(plan));
            // A published single-file helper can replace an installed application while its parent exits.
            File.Copy(Product.Exe,Path.Combine(folder,"ClickHide.Update.exe"));return folder;
        }
        catch{Directory.Delete(folder,true);throw;}
    }
    public static void Launch(string folder)
    {
        ProcessStartInfo start=new(Path.Combine(folder,"ClickHide.Update.exe")){UseShellExecute=false,CreateNoWindow=true};
        start.ArgumentList.Add("--install-update");start.ArgumentList.Add(folder);Process.Start(start)?.Dispose();
    }
    public static async Task<int> Run(string folder)
    {
        try
        {
            folder=Path.GetFullPath(folder);if(Path.GetDirectoryName(folder)!=Path.GetFullPath(Jobs)||!Guid.TryParseExact(Path.GetFileName(folder),"N",out _))throw new IOException("Недопустимое задание обновления");
            NoLinks(folder);if(new FileInfo(Path.Combine(folder,"plan.json")).Length>16384)throw new IOException("Недопустимое задание обновления");
            InstallPlan plan=JsonSerializer.Deserialize<InstallPlan>(File.ReadAllText(Path.Combine(folder,"plan.json")))??throw new IOException("Нет задания обновления");
            if(plan.Parent<=0)throw new IOException("Нет родительского процесса");
            try
            {
                using Process parent=Process.GetProcessById(plan.Parent);
                if(!parent.HasExited)
                {
                    try{if(parent.StartTime.ToUniversalTime().Ticks!=plan.ParentStarted||!string.Equals(parent.MainModule?.FileName,plan.ParentPath,StringComparison.OrdinalIgnoreCase))throw new IOException("Родитель обновления изменился");}
                    catch(InvalidOperationException)when(parent.HasExited){}
                    catch(System.ComponentModel.Win32Exception)when(parent.HasExited){}
                }
                await parent.WaitForExitAsync().WaitAsync(TimeSpan.FromSeconds(60));
            }
            catch(ArgumentException){} // Parent has already exited.
            Release release=Updates.Verify(File.ReadAllText(Path.Combine(folder,"manifest.json")));
            if(release.Build<=Updates.CurrentBuild)throw new IOException("Обновление не новее установленной версии");
            string executable=Install(Path.Combine(folder,"package.zip"),release,Home);
            RepairLinks(executable,plan.Desktop,plan.ParentPath);
            Process.Start(new ProcessStartInfo(executable){UseShellExecute=true,WorkingDirectory=Path.GetDirectoryName(executable)})?.Dispose();
            File.WriteAllText(Path.Combine(folder,"completed"),release.Build.ToString());
            return 0;
        }
        catch(Exception error)
        {
            try{File.WriteAllText(Path.Combine(Product.Data,"update-error.log"),NativeSession.Redact(error.Message));}catch{}
            System.Windows.MessageBox.Show("Не удалось установить обновление. Текущая версия и данные сохранены.\n\n"+NativeSession.Redact(error.Message),"ClickHide",System.Windows.MessageBoxButton.OK,System.Windows.MessageBoxImage.Error);return 1;
        }
    }
    // Only a signed release may reach this method from an entry point. The destination
    // is fixed to this user's Programs directory, never supplied by the download.
    internal static string Install(string archive,Release release,string home)
    {
        NoLinks(home);PrivateDirectory(home);string versions=Path.Combine(home,"versions");PrivateDirectory(versions);
        string target=Path.Combine(versions,release.Build+"-"+release.Sha256[..12]);NoLinks(target);
        string stage=Path.Combine(versions,"stage-"+Guid.NewGuid().ToString("N"));PrivateDirectory(stage);
        try
        {
            using(FileStream input=new(archive,FileMode.Open,FileAccess.Read,FileShare.Read))
            {
                if(input.Length!=release.Size||!Convert.ToHexString(SHA256.HashData(input)).Equals(release.Sha256,StringComparison.OrdinalIgnoreCase))throw new IOException("Контрольная сумма установщика не совпала");
                input.Position=0;Extract(input,stage);
            }
            string executable=Path.Combine(stage,"ClickHide.exe");
            foreach(string required in new[]{"ClickHide.exe","vendor/sing-box.exe","vendor/xray.exe","vendor/mieru.exe","vendor/wintun.dll","vendor/libcronet.dll","Assets/clickhide.ico","Assets/rules/geoip-ru.srs","Assets/rules/geosite-category-ru.srs"})
                if(!File.Exists(Path.Combine(stage,required))||new FileInfo(Path.Combine(stage,required)).Length<16)throw new IOException("В обновлении отсутствует "+required);
            using(var pe=File.OpenRead(executable)){if(pe.ReadByte()!='M'||pe.ReadByte()!='Z')throw new IOException("Неверный EXE в обновлении");}
            File.WriteAllText(Path.Combine(stage,"clickhide-install.json"),JsonSerializer.Serialize(release));
            // A complete version appears atomically. An interrupted extraction cannot replace the working version.
            if(Directory.Exists(target))
            {
                // Do not trust a previous partial or user-modified target. Choose a fresh version directory.
                target+="-"+Guid.NewGuid().ToString("N");
            }
            Directory.Move(stage,target);return Path.Combine(target,"ClickHide.exe");
        }
        finally{if(Directory.Exists(stage)){NoLinks(stage);Directory.Delete(stage,true);}}
    }
    internal static void Extract(Stream stream,string destination)
    {
        using ZipArchive zip=new(stream,ZipArchiveMode.Read,true);if(zip.Entries.Count>2000)throw new IOException("Слишком много файлов в архиве");
        HashSet<string> names=new(StringComparer.OrdinalIgnoreCase);long total=0;
        foreach(ZipArchiveEntry entry in zip.Entries)
        {
            string name=entry.FullName.Replace('\\','/');
            if(!name.StartsWith("ClickHide/",StringComparison.Ordinal)||name.Contains(':')||name.StartsWith('/')||(entry.ExternalAttributes&0x400)!=0||((entry.ExternalAttributes>>16)&0xF000)==0xA000)throw new IOException("Недопустимый путь в обновлении");
            string relative=name[10..];if(relative.Length==0)continue;
            string[] parts=relative.TrimEnd('/').Split('/');
            if(parts.Any(x=>x.Length==0||x is "." or ".."||x.EndsWith('.')||x.EndsWith(' ')||System.Text.RegularExpressions.Regex.IsMatch(x,@"[\x00-\x1f<>|?*]|^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\.|$)",System.Text.RegularExpressions.RegexOptions.IgnoreCase)))throw new IOException("Недопустимое имя файла обновления");
            string path=Path.GetFullPath(Path.Combine(destination,relative));
            if(!path.StartsWith(Path.GetFullPath(destination)+Path.DirectorySeparatorChar,StringComparison.OrdinalIgnoreCase)||!names.Add(path))throw new IOException("Повторяющийся путь обновления");
            total+=entry.Length;if(entry.Length>300L*1024*1024||total>1200L*1024*1024)throw new IOException("Обновление слишком большое после распаковки");
            if(name.EndsWith('/')){Directory.CreateDirectory(path);continue;}
            Directory.CreateDirectory(Path.GetDirectoryName(path)!);using Stream content=entry.Open();using FileStream output=new(path,FileMode.CreateNew,FileAccess.Write,FileShare.None);content.CopyTo(output);
        }
    }
    public static void CleanupCompletedJobs()
    {
        if(!Directory.Exists(Jobs))return;
        foreach(string folder in Directory.EnumerateDirectories(Jobs))try
        {
            if(!Guid.TryParseExact(Path.GetFileName(folder),"N",out _)||!File.Exists(Path.Combine(folder,"completed")))continue;
            NoLinks(folder);var entries=Directory.GetFileSystemEntries(folder);
            if(entries.Any(e=>Directory.Exists(e)||(File.GetAttributes(e)&FileAttributes.ReparsePoint)!=0||!new[]{"ClickHide.Update.exe","package.zip","manifest.json","plan.json","completed"}.Contains(Path.GetFileName(e))))continue;
            // Delete the executable first; if its helper is still running, keep the entire job for next launch.
            File.Delete(Path.Combine(folder,"ClickHide.Update.exe"));
            foreach(string e in entries.Where(e=>Path.GetFileName(e)!="ClickHide.Update.exe"))File.Delete(e);
            Directory.Delete(folder);
        }
        catch(IOException){}catch(UnauthorizedAccessException){}
    }
    internal static void RepairLinks(string executable,bool desktop,string previous)
    {
        Shortcuts.Write(Shortcuts.StartPath,executable,Path.GetDirectoryName(executable)!);
        if(desktop||File.Exists(Shortcuts.DesktopPath)&&string.Equals(Shortcuts.Target(Shortcuts.DesktopPath),previous,StringComparison.OrdinalIgnoreCase))Shortcuts.Write(Shortcuts.DesktopPath,executable,Path.GetDirectoryName(executable)!);
        using RegistryKey? run=Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Run",true);
        if(run?.GetValue("ClickHide") is string value&&value.StartsWith("\""+previous+"\"",StringComparison.OrdinalIgnoreCase))run.SetValue("ClickHide","\""+executable+"\" --background");
        Shortcuts.RegisterProtocol(executable);
    }
}
