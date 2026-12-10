using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using Microsoft.Win32;

namespace ClickHide;

internal sealed record InstalledApp(string Name,string Path);

internal static class InstalledApps
{
    private static readonly StringComparer Paths=StringComparer.OrdinalIgnoreCase;
    private const string AppPaths=@"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths";
    private static readonly EnumerationOptions Scan=new(){IgnoreInaccessible=true,AttributesToSkip=FileAttributes.ReparsePoint};
    private static readonly string[] Discord={"Discord","DiscordPTB","DiscordCanary"};

    internal static IReadOnlyList<InstalledApp> Discover()
    {
        Dictionary<string,InstalledApp> apps=new(Paths);
        void Add(string? path,string? name=null)
        {
            if(string.IsNullOrWhiteSpace(path))return;
            try{
                path=Environment.ExpandEnvironmentVariables(path.Trim().Trim('"'));
                if(Path.GetFileName(path).Equals("Update.exe",StringComparison.OrdinalIgnoreCase)&&Path.GetDirectoryName(path) is string root)
                    path=DiscordExecutables(root).FirstOrDefault()??path;
                if(!File.Exists(path)||!path.EndsWith(".exe",StringComparison.OrdinalIgnoreCase)||Skip(path))return;
                path=AppRules.Normalize(path);
                if(apps.ContainsKey(path))return;
                name??=FileVersionInfo.GetVersionInfo(path).ProductName;
                apps.Add(path,new(string.IsNullOrWhiteSpace(name)?Path.GetFileNameWithoutExtension(path):name,path));
            }catch(Exception error)when(error is IOException or UnauthorizedAccessException or ArgumentException or System.ComponentModel.Win32Exception){}
        }

        foreach(var folder in new[]{Environment.SpecialFolder.Programs,Environment.SpecialFolder.CommonPrograms})
        {
            string start=Environment.GetFolderPath(folder);
            if(!Directory.Exists(start))continue;
            try{
                foreach(string link in Directory.EnumerateFiles(start,"*.lnk",new EnumerationOptions{RecurseSubdirectories=true,IgnoreInaccessible=true,AttributesToSkip=FileAttributes.ReparsePoint,MaxRecursionDepth=6})){
                    try{Add(Shortcuts.Target(link),Path.GetFileNameWithoutExtension(link));}
                    catch(Exception error)when(error is System.Runtime.InteropServices.COMException or IOException or UnauthorizedAccessException or System.ComponentModel.Win32Exception){}
                }
            }catch(IOException){}catch(UnauthorizedAccessException){}
        }
        foreach(var hive in new[]{RegistryHive.CurrentUser,RegistryHive.LocalMachine})
        foreach(var view in new[]{RegistryView.Registry64,RegistryView.Registry32})
        {
            try{
                using var registry=RegistryKey.OpenBaseKey(hive,view);
                using var entries=registry.OpenSubKey(AppPaths);
                if(entries!=null)foreach(string entry in entries.GetSubKeyNames()){
                    using var app=entries.OpenSubKey(entry);
                    Add(app?.GetValue(null) as string);
                }
                using var steam=registry.OpenSubKey(@"SOFTWARE\Valve\Steam");
                string? location=steam?.GetValue("SteamPath") as string??steam?.GetValue("InstallPath") as string;
                if(!string.IsNullOrWhiteSpace(location))Add(Path.Combine(location,"steam.exe"),"Steam");
            }catch(IOException){}catch(UnauthorizedAccessException){}catch(System.Security.SecurityException){}
        }
        foreach(string variant in Discord)
            Add(DiscordExecutables(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),variant)).FirstOrDefault(),variant);
        foreach(var folder in new[]{Environment.SpecialFolder.ProgramFiles,Environment.SpecialFolder.ProgramFilesX86}){
            string root=Environment.GetFolderPath(folder);
            if(root.Length==0)continue;
            Add(Path.Combine(root,"Mozilla Firefox","firefox.exe"),"Mozilla Firefox");
            Add(Path.Combine(root,"Steam","steam.exe"),"Steam");
        }
        return apps.Values.OrderBy(app=>app.Name,StringComparer.CurrentCultureIgnoreCase).ThenBy(app=>app.Path,Paths).ToArray();
    }

    private static bool Skip(string path)
    {
        string file=Path.GetFileNameWithoutExtension(path);
        return file.Equals("Update",StringComparison.OrdinalIgnoreCase)||file.Equals("msiexec",StringComparison.OrdinalIgnoreCase)
            ||file.StartsWith("unins",StringComparison.OrdinalIgnoreCase)||file.Equals("setup",StringComparison.OrdinalIgnoreCase);
    }

    private static IEnumerable<string> DiscordExecutables(string root)
    {
        string? executable=Discord.FirstOrDefault(name=>Paths.Equals(name,Path.GetFileName(root)));
        if(executable==null||!Directory.Exists(root))return Array.Empty<string>();
        try{
            return Directory.EnumerateDirectories(root,"app-*",Scan)
                .Select(path=>(Path:path,Version:Version.TryParse(Path.GetFileName(path).AsSpan(4),out Version? version)?version:null))
                .Where(entry=>entry.Version!=null).OrderByDescending(entry=>entry.Version)
                .Select(entry=>Path.Combine(entry.Path,executable+".exe")).Where(File.Exists).ToArray();
        }catch(IOException){return Array.Empty<string>();}catch(UnauthorizedAccessException){return Array.Empty<string>();}
    }

    internal static IEnumerable<string> RelatedExecutables(string executable)
    {
        string? directory=Path.GetDirectoryName(executable);
        if(directory==null)return Array.Empty<string>();
        string name=Path.GetFileNameWithoutExtension(executable);
        if(Discord.Contains(name,Paths)){
            if(Paths.Equals(name,Path.GetFileName(directory)))return DiscordExecutables(directory);
            if(Path.GetFileName(directory).StartsWith("app-",StringComparison.OrdinalIgnoreCase)
                &&Path.GetDirectoryName(directory) is string root&&Paths.Equals(name,Path.GetFileName(root)))
                return DiscordExecutables(root).Concat(new[]{Path.Combine(root,name+".exe")}.Where(File.Exists));
        }
        if(!name.Equals("steam",StringComparison.OrdinalIgnoreCase))return Array.Empty<string>();
        string cef=Path.Combine(directory,"bin","cef");
        if(!Directory.Exists(cef))return Array.Empty<string>();
        try{
            return Directory.EnumerateDirectories(cef,"cef.*",Scan)
                .Select(path=>Path.Combine(path,"steamwebhelper.exe")).Where(File.Exists).ToArray();
        }catch(IOException){return Array.Empty<string>();}catch(UnauthorizedAccessException){return Array.Empty<string>();}
    }
}
