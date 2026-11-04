using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Security.AccessControl;
using System.Security.Cryptography;
using System.Security.Principal;
using System.Text.Json;

namespace ClickHide;
internal sealed class RuntimeFiles:IDisposable
{
    private readonly bool elevated,copyAssets;private readonly RuntimeFiles? shared;private static readonly object VerifyGate=new();private static bool verified;
    public string Root{get;}public string Vendor=>shared?.Vendor??(copyAssets?Path.Combine(Root,"vendor"):Path.Combine(Product.Base,"vendor"));public string Rules=>shared?.Rules??(copyAssets?Path.Combine(Root,"rules"):Path.Combine(Product.Base,"Assets","rules"));
    private readonly string parent;
    public RuntimeFiles(bool elevated=false,RuntimeFiles? shared=null,bool copyAssets=false)
    {
        this.elevated=elevated;this.shared=shared;this.copyAssets=elevated||copyAssets;
        if(shared!=null&&shared.elevated!=elevated)throw new IOException("Уровень доступа runtime не совпал");
        parent=shared!=null?Path.Combine(shared.Root,"sessions"):elevated?Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData),"ClickHideRuntime"):Path.Combine(Product.Data,"runtime");
        var admins=new SecurityIdentifier(WellKnownSidType.BuiltinAdministratorsSid,null);
        var system=new SecurityIdentifier(WellKnownSidType.LocalSystemSid,null);
        DirectorySecurity security=new();security.SetAccessRuleProtection(true,false);
        var inherit=InheritanceFlags.ContainerInherit|InheritanceFlags.ObjectInherit;
        security.AddAccessRule(new(system,FileSystemRights.FullControl,inherit,PropagationFlags.None,AccessControlType.Allow));
        security.AddAccessRule(new(elevated?admins:WindowsIdentity.GetCurrent().User!,FileSystemRights.FullControl,inherit,PropagationFlags.None,AccessControlType.Allow));
        if(elevated)security.SetOwner(admins);
        DirectoryInfo parentInfo=new(parent);
        if(!parentInfo.Exists)parentInfo.Create(security);
        parentInfo.Refresh();
        if((parentInfo.Attributes&FileAttributes.ReparsePoint)!=0)throw new IOException("Недопустимый каталог runtime");
        if(elevated)
        {
            var owner=(SecurityIdentifier)parentInfo.GetAccessControl(AccessControlSections.Owner).GetOwner(typeof(SecurityIdentifier))!;
            if(!owner.Equals(admins)&&!owner.Equals(system))throw new IOException("Служебный каталог ClickHideRuntime принадлежит обычному пользователю. Удалите его вручную от администратора перед запуском VPN.");
            parentInfo.SetAccessControl(security);
        }
        Root=Path.Combine(parent,Guid.NewGuid().ToString("N"));
        new DirectoryInfo(Root).Create(security);
        try
        {
            if(shared!=null){}
            else if(this.copyAssets){Directory.CreateDirectory(Vendor);Directory.CreateDirectory(Rules);VerifyAndCopy();}
            else lock(VerifyGate){if(!verified){VerifyAndCopy();verified=true;}}
        }
        catch{Dispose();throw;}
    }

    private void VerifyAndCopy(){using Stream resource=typeof(RuntimeFiles).Assembly.GetManifestResourceStream("ClickHide.native-hashes.json")??throw new IOException("Нет списка ядер");var hashes=JsonSerializer.Deserialize<Dictionary<string,string>>(resource)??throw new IOException();foreach(var pair in hashes){string source=Path.Combine(Product.Base,pair.Key),dest=Path.Combine(pair.Key.StartsWith("vendor/")?Vendor:Rules,Path.GetFileName(pair.Key));using var input=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);using Stream output=copyAssets?new FileStream(dest,FileMode.CreateNew,FileAccess.Write,FileShare.None):Stream.Null;using var hash=IncrementalHash.CreateHash(HashAlgorithmName.SHA256);byte[] buffer=new byte[65536];int n;while((n=input.Read(buffer))>0){hash.AppendData(buffer,0,n);output.Write(buffer,0,n);}if(!Convert.ToHexString(hash.GetHashAndReset()).Equals(pair.Value,StringComparison.OrdinalIgnoreCase))throw new IOException("Повреждено ядро или правило: "+Path.GetFileName(source));}}
    public string Write(string name,string json){if(Path.GetFileName(name)!=name)throw new IOException();string target=Path.Combine(Root,name);Store.Atomic(target,System.Text.Encoding.UTF8.GetBytes(json));return target;}
    public void Dispose(){string full=Path.GetFullPath(Root),basePath=Path.GetFullPath(parent)+Path.DirectorySeparatorChar;if(!full.StartsWith(basePath,StringComparison.OrdinalIgnoreCase)||!Guid.TryParseExact(Path.GetFileName(full),"N",out _))return;try{SafeDelete(new DirectoryInfo(full));}catch{}}
    private static void SafeDelete(DirectoryInfo directory){if(!directory.Exists)return;if((directory.Attributes&FileAttributes.ReparsePoint)!=0){directory.Delete();return;}foreach(FileInfo file in directory.EnumerateFiles())file.Delete();foreach(DirectoryInfo child in directory.EnumerateDirectories())SafeDelete(child);directory.Delete();}
}
