using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using Microsoft.Win32;
using System.Xml;
using System.Xml.Linq;

namespace ClickHide;

internal sealed record InstalledApp(string Name,string Path);

internal static class InstalledApps
{
    private static readonly StringComparer Paths=StringComparer.OrdinalIgnoreCase;
    private const string AppPaths=@"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths";
    private static readonly EnumerationOptions Scan=new(){IgnoreInaccessible=true,AttributesToSkip=FileAttributes.ReparsePoint};
    private static readonly string[] Discord={"Discord","DiscordPTB","DiscordCanary"};

    private const string Uninstall=@"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall";
    private const string Packages=@"Software\Classes\Local Settings\Software\Microsoft\Windows\CurrentVersion\AppModel\Repository\Packages";

    private static bool Inaccessible(Exception e)=>e is IOException or UnauthorizedAccessException
        or System.Security.SecurityException or ArgumentException or NotSupportedException
        or System.ComponentModel.Win32Exception or InvalidOperationException or XmlException;

    private static string? LocalPath(string? value)
    {
        if(string.IsNullOrWhiteSpace(value))return null;
        string path=Environment.ExpandEnvironmentVariables(value.Trim().Trim('"'));
        if(path.Length>2048||path.Any(char.IsControl)||!Path.IsPathFullyQualified(path)
            ||path[1]!=':')return null;
        path=Path.GetFullPath(path);
        return path.Length<=2048?path:null;
    }

    internal static string? IconPath(string? value)
    {
        if(value==null)return null;
        int comma=value.LastIndexOf(',');
        if(comma>=0&&int.TryParse(value.AsSpan(comma+1),out _))value=value[..comma];
        return LocalPath(value);
    }

    private static void RegistryEntries(RegistryKey registry,string path,Action<RegistryKey> read)
    {
        try{
            using var entries=registry.OpenSubKey(path);
            if(entries==null)return;
            foreach(string key in entries.GetSubKeyNames()){
                try{
                    using var entry=entries.OpenSubKey(key);
                    if(entry!=null)read(entry);
                }catch(Exception e)when(Inaccessible(e)){}
            }
        }catch(Exception e)when(Inaccessible(e)){}
    }

    internal static void PackagePrograms(string root,Action<string?,string?> add)
    {
        // Only declared applications, never extension handlers or commands from a manifest.
        string manifest=Path.Combine(root,"AppxManifest.xml");
        if(!File.Exists(manifest))return;
        using var reader=XmlReader.Create(manifest,new XmlReaderSettings{
            DtdProcessing=DtdProcessing.Prohibit,XmlResolver=null,MaxCharactersInDocument=4*1024*1024});
        var package=XElement.Load(reader);
        XNamespace ns=package.Name.Namespace;
        var applications=package.Element(ns+"Applications");
        if(applications==null)return;
        foreach(var app in applications.Elements(ns+"Application")){
            string? exe=(string?)app.Attribute("Executable");
            if(string.IsNullOrWhiteSpace(exe)||Path.IsPathRooted(exe)||!exe.EndsWith(".exe",StringComparison.OrdinalIgnoreCase))continue;
            string path=Path.GetFullPath(exe,root);
            if(!path.StartsWith(Path.TrimEndingDirectorySeparator(root)+Path.DirectorySeparatorChar,StringComparison.OrdinalIgnoreCase))continue;
            var visual=app.Elements().FirstOrDefault(e=>e.Name.LocalName=="VisualElements");
            string? name=(string?)visual?.Attribute("DisplayName");
            add(path,name?.StartsWith("ms-resource:",StringComparison.OrdinalIgnoreCase)==true?null:name);
        }
    }

    internal static void InstallationPrograms(string root,Action<string?,string?> add)
    {
        if(!Directory.Exists(root)||Path.GetPathRoot(root)==root
            ||Paths.Equals(root,Environment.SystemDirectory)||Paths.Equals(root,Environment.GetFolderPath(Environment.SpecialFolder.Windows))
            ||(File.GetAttributes(root)&FileAttributes.ReparsePoint)!=0)return;
        // Restrict discovery to the installation itself and common binary folders.
        foreach(string folder in new[]{root,Path.Combine(root,"bin"),Path.Combine(root,"bin","x64")}){
            if(!Directory.Exists(folder)||(File.GetAttributes(folder)&FileAttributes.ReparsePoint)!=0)continue;
            foreach(string file in Directory.EnumerateFiles(folder,"*.exe",Scan))
                if(!Skip(file))add(file,Path.GetFileNameWithoutExtension(file));
        }
    }

    internal static IReadOnlyList<InstalledApp> Discover()
    {
        Dictionary<string,InstalledApp> apps=new(Paths);
        void Add(string? path,string? name=null)
        {
            if(string.IsNullOrWhiteSpace(path))return;
            try{
                path=LocalPath(path);
                if(path==null)return;
                if(Path.GetFileName(path).Equals("Update.exe",StringComparison.OrdinalIgnoreCase)&&Path.GetDirectoryName(path) is string root)
                    path=DiscordExecutables(root).FirstOrDefault()??path;
                if(!path.EndsWith(".exe",StringComparison.OrdinalIgnoreCase)||Skip(path)||!File.Exists(path))return;
                path=AppRules.Normalize(path);
                if(apps.ContainsKey(path))return;
                if(string.IsNullOrWhiteSpace(name)){
                    try{name=FileVersionInfo.GetVersionInfo(path).ProductName;}
                    catch(Exception e)when(Inaccessible(e)){}
                }
                apps.Add(path,new(string.IsNullOrWhiteSpace(name)?Path.GetFileNameWithoutExtension(path):name,path));
            }catch(Exception error)when(Inaccessible(error)){}
        }

        foreach(var folder in new[]{Environment.SpecialFolder.Programs,Environment.SpecialFolder.CommonPrograms,
            Environment.SpecialFolder.DesktopDirectory,Environment.SpecialFolder.CommonDesktopDirectory})
        {
            string start=Environment.GetFolderPath(folder);
            if(!Directory.Exists(start))continue;
            try{
                foreach(string link in Directory.EnumerateFiles(start,"*.lnk",new EnumerationOptions{RecurseSubdirectories=folder is Environment.SpecialFolder.Programs or Environment.SpecialFolder.CommonPrograms,IgnoreInaccessible=true,AttributesToSkip=FileAttributes.ReparsePoint,MaxRecursionDepth=6})){
                    try{Add(Shortcuts.Target(link),Path.GetFileNameWithoutExtension(link));}
                    catch(Exception error)when(error is System.Runtime.InteropServices.COMException||Inaccessible(error)){}
                }
            }catch(IOException){}catch(UnauthorizedAccessException){}
        }
        HashSet<string> locations=new(Paths);
        foreach(var hive in new[]{RegistryHive.CurrentUser,RegistryHive.LocalMachine})
        foreach(var view in new[]{RegistryView.Registry64,RegistryView.Registry32})
        {
            try{
                using var registry=RegistryKey.OpenBaseKey(hive,view);
                RegistryEntries(registry,AppPaths,app=>Add(app.GetValue(null) as string));
                RegistryEntries(registry,Uninstall,app=>{
                    Add(IconPath(app.GetValue("DisplayIcon") as string),app.GetValue("DisplayName") as string);
                    if(LocalPath(app.GetValue("InstallLocation") as string) is string root)
                        locations.Add(Path.TrimEndingDirectorySeparator(root));
                });
                if(hive==RegistryHive.CurrentUser&&view==RegistryView.Registry64)
                    RegistryEntries(registry,Packages,app=>{
                        if(LocalPath(app.GetValue("PackageRootFolder") as string) is string root)PackagePrograms(root,Add);
                    });
                using var steam=registry.OpenSubKey(@"SOFTWARE\Valve\Steam");
                string? location=steam?.GetValue("SteamPath") as string??steam?.GetValue("InstallPath") as string;
                if(!string.IsNullOrWhiteSpace(location))Add(Path.Combine(location,"steam.exe"),"Steam");
            }catch(IOException){}catch(UnauthorizedAccessException){}catch(System.Security.SecurityException){}
        }
        using var current=Process.GetCurrentProcess();
        string windows=Environment.GetFolderPath(Environment.SpecialFolder.Windows)+Path.DirectorySeparatorChar;
        foreach(var process in Process.GetProcesses()){
            using(process)try{
                if(process.SessionId==current.SessionId&&process.MainModule?.FileName is string image
                    &&!image.StartsWith(windows,StringComparison.OrdinalIgnoreCase))Add(image);
            }catch(Exception e)when(Inaccessible(e)){}
        }
        string local=Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        foreach(string folder in new[]{Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),Path.Combine(local,"Programs")}){
            if(!Directory.Exists(folder))continue;
            try{
                foreach(string directory in Directory.EnumerateDirectories(folder,"*",Scan))locations.Add(directory);
            }catch(Exception e)when(Inaccessible(e)){}
        }
        foreach(string variant in Discord)
            Add(DiscordExecutables(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),variant)).FirstOrDefault(),variant);
        foreach(var folder in new[]{Environment.SpecialFolder.ProgramFiles,Environment.SpecialFolder.ProgramFilesX86}){
            string root=Environment.GetFolderPath(folder);
            if(root.Length==0)continue;
            Add(Path.Combine(root,"Mozilla Firefox","firefox.exe"),"Mozilla Firefox");
            Add(Path.Combine(root,"Steam","steam.exe"),"Steam");
        }
        // Put registered apps before additional tools found only by scanning installation folders.
        var primary=apps.Keys.ToHashSet(Paths);
        foreach(string directory in locations){
            try{InstallationPrograms(directory,Add);}
            catch(Exception e)when(Inaccessible(e)){}
        }
        return apps.Values.OrderByDescending(app=>primary.Contains(app.Path))
            .ThenBy(app=>app.Name,StringComparer.CurrentCultureIgnoreCase).ThenBy(app=>app.Path,Paths).ToArray();
    }

    private static bool Skip(string path)
    {
        string file=Path.GetFileNameWithoutExtension(path);
        return file.Equals("Update",StringComparison.OrdinalIgnoreCase)||file.Equals("msiexec",StringComparison.OrdinalIgnoreCase)
            ||file.EndsWith("Updater",StringComparison.OrdinalIgnoreCase)||file.EndsWith("Uninstall",StringComparison.OrdinalIgnoreCase)
            ||file.StartsWith("crashpad_handler",StringComparison.OrdinalIgnoreCase)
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
