using System;
using System.IO;
using System.Runtime.InteropServices;
using Microsoft.Win32;

namespace ClickHide;
internal static class Shortcuts
{
    private const string Marker="ClickHide Windows application";
    internal static string StartPath=>Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs),"Click.lnk");
    internal static string DesktopPath=>Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),"Click.lnk");
    internal static string LegacyStartPath=>Path.Combine(Path.GetDirectoryName(StartPath)!,"ClickHide.lnk");
    internal static string LegacyDesktopPath=>Path.Combine(Path.GetDirectoryName(DesktopPath)!,"ClickHide.lnk");
    public static void StartMenu()=>UpdateStart(Product.Exe);
    public static void Desktop(bool enabled){if(enabled)UpdateDesktop(Product.Exe);else{Remove(DesktopPath);Remove(LegacyDesktopPath);}}
    internal static void UpdateStart(string executable)
    {
        Write(StartPath,executable,Path.GetDirectoryName(executable)!);
        Remove(LegacyStartPath);
    }
    internal static void UpdateDesktop(string executable)
    {
        Write(DesktopPath,executable,Path.GetDirectoryName(executable)!);
        Remove(LegacyDesktopPath);
    }
    internal static string ProtocolCommand(string executable)=>"\""+executable+"\" \"%1\"";
    internal static void RegisterProtocol(string executable,string registryPath=@"Software\Classes\clickhide")
    {
        using RegistryKey key=Registry.CurrentUser.CreateSubKey(registryPath);
        key.SetValue("","URL:ClickHide subscription");key.SetValue("URL Protocol","");
        using RegistryKey icon=key.CreateSubKey("DefaultIcon");icon.SetValue("","\""+executable+"\",0");
        using RegistryKey command=key.CreateSubKey(@"shell\open\command");command.SetValue("",ProtocolCommand(executable));
    }
    internal static void Write(string path,string executable,string directory)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);object? shell=null,link=null;
        try
        {
            Type type=Type.GetTypeFromProgID("WScript.Shell")??throw new IOException("Windows Script Host недоступен");
            shell=Activator.CreateInstance(type)!;dynamic shortcut=((dynamic)shell).CreateShortcut(path);link=shortcut;
            if(File.Exists(path)&&shortcut.TargetPath==executable&&shortcut.IconLocation==executable+",0")return;
            shortcut.TargetPath=executable;shortcut.WorkingDirectory=directory;shortcut.Arguments="";shortcut.Description=Marker;shortcut.IconLocation=executable+",0";shortcut.Save();
        }
        finally{if(link!=null)Marshal.FinalReleaseComObject(link);if(shell!=null)Marshal.FinalReleaseComObject(shell);}
    }
    internal static string Target(string path)
    {
        object? shell=null,link=null;
        try{shell=Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell")!)!;link=((dynamic)shell).CreateShortcut(path);return (string)((dynamic)link).TargetPath;}
        finally{if(link!=null)Marshal.FinalReleaseComObject(link);if(shell!=null)Marshal.FinalReleaseComObject(shell);}
    }
    private static void Remove(string path)
    {
        if(!File.Exists(path))return;object? shell=null,link=null;
        try{shell=Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell")!)!;link=((dynamic)shell).CreateShortcut(path);if((string)((dynamic)link).Description==Marker)File.Delete(path);}
        finally{if(link!=null)Marshal.FinalReleaseComObject(link);if(shell!=null)Marshal.FinalReleaseComObject(shell);}
    }
}
