using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Nodes;
using ClickHide;
internal static partial class Tests
{
    static void DualFeatures(){
        Preferences rules=new(){AppRouting=true,DefaultAppRoute="direct",DirectApps=new(){@"C:\Apps\Direct.exe"},VpnApps=new(){@"C:\Apps\Tunnel.exe"}};rules.Validate();
        Check(rules.DirectApps.Count==1&&rules.VpnApps.Count==1,"Two program route lists coexist");
        Reject(()=>AppRules.Parse("relative.exe"),"Program rules reject ambiguous relative paths");
        Preferences clash=new(){DirectApps=new(){@"C:\Apps\Test.exe"},VpnApps=new(){@"c:\apps\test.exe"}};Reject(clash.Validate,"Program cannot have conflicting routes, including case variants");
        JsonObject config=Configuration.Sing(Sample(),rules,2080,"fixture","fixture",Path.Combine(Root,"none"),Path.Combine(Root,"vendor"),1080);
        string json=config.ToJsonString();Check(json.Contains("process_path")&&json.Contains("Direct.exe")&&json.Contains("Tunnel.exe")&&config["route"]!["final"]!.GetValue<string>()=="direct","Native config includes both program routes and fallback");
        string native=Path.GetFullPath(Path.Combine(AppContext.BaseDirectory,"../../../../../vendor/sing-box.exe"));string file=Path.Combine(Root,"dual-native-config.json");File.WriteAllText(file,json);try{System.Diagnostics.ProcessStartInfo start=new(native){UseShellExecute=false,CreateNoWindow=true,RedirectStandardOutput=true,RedirectStandardError=true};start.ArgumentList.Add("check");start.ArgumentList.Add("-c");start.ArgumentList.Add(file);using var process=System.Diagnostics.Process.Start(start)!;string error=process.StandardError.ReadToEnd();process.WaitForExit();Check(process.ExitCode==0,"Real Windows core accepts simultaneous process and DNS rules: "+error);}finally{File.Delete(file);}
        Check(config["dns"]!["rules"]!.AsArray().Any(r=>r?["process_path"]!=null)&&config["dns"]!["final"]!.GetValue<string>()=="bootstrap","Program DNS policy follows explicit and default routes");
        DateTimeOffset now=DateTimeOffset.UtcNow;long expiry=now.ToUnixTimeSeconds()+3*86400;Check(AppRules.Due(expiry,0,now)&&!AppRules.Due(expiry,expiry,now)&&!AppRules.Due(0,0,now),"Three-day reminders ignore repeats and unknown expiry");
        AppState state=new(){Preferences=rules};state.Nodes.Add(Sample());state.Selected=state.Nodes[0].Id;string password="fixture-dual-password";
        byte[] copy=PortableBackup.Export(state,password);Check(copy.AsSpan(0,4).SequenceEqual("CHW2"u8)&&PortableBackup.Inspect(copy,password).State.Nodes.Count==1,"Compressed encrypted Windows backup round-trips");
        Reject(()=>PortableBackup.Inspect(copy,"wrong-password"),"Windows backup wrong password rejected");byte[] damaged=copy.ToArray();damaged[^1]^=1;Reject(()=>PortableBackup.Inspect(damaged,password),"Windows backup tampering rejected");
        var settingsOnly=PortableBackup.Inspect(PortableBackup.Export(state,password,false,true),password);Check(!settingsOnly.Servers&&settingsOnly.State.Nodes.Count==0&&settingsOnly.State.Preferences.VpnApps.Count==1,"Excluded servers are absent from settings-only backup");
        var serversOnly=PortableBackup.Inspect(PortableBackup.Export(state,password,true,false),password);Check(!serversOnly.Settings&&serversOnly.State.Preferences.VpnApps.Count==0,"Excluded rules are absent from servers-only backup");
        string link=PortableBackup.Link(copy);Check(PortableBackup.Decode(link).SequenceEqual(copy),"Self-contained Windows backup link round-trips");
        byte[] random=RandomNumberGenerator.GetBytes(4000);var frames=PortableBackup.Frames(random);Check(PortableBackup.Decode(PortableBackup.Collect(frames.AsEnumerable().Reverse())).SequenceEqual(random),"Multiple Windows backup QR parts reassemble in any order");
        Reject(()=>PortableBackup.Collect(frames.Take(1)),"Incomplete QR backup rejected");
        byte[] plain=JsonSerializer.SerializeToUtf8Bytes(state,Product.Json),salt=RandomNumberGenerator.GetBytes(16),nonce=RandomNumberGenerator.GetBytes(12),key=Rfc2898DeriveBytes.Pbkdf2(password,salt,180000,HashAlgorithmName.SHA256,32),cipher=new byte[plain.Length],tag=new byte[16];using(AesGcm aes=new(key,16))aes.Encrypt(nonce,plain,cipher,tag,"ClickHide-Windows-1"u8);
        byte[] legacy="CHW1"u8.ToArray().Concat(salt).Concat(nonce).Concat(tag).Concat(cipher).ToArray();Check(PortableBackup.Inspect(legacy,password).State.Nodes.Count==1,"Existing CHW1 backups remain readable");CryptographicOperations.ZeroMemory(plain);CryptographicOperations.ZeroMemory(key);
    }
    static System.Collections.Generic.IEnumerable<System.Windows.DependencyObject> DualTree(System.Windows.DependencyObject root){yield return root;for(int i=0;i<System.Windows.Media.VisualTreeHelper.GetChildrenCount(root);i++)foreach(var child in DualTree(System.Windows.Media.VisualTreeHelper.GetChild(root,i)))yield return child;}
    static void DualUi(MainWindow window,Action<string> capture){
        foreach(string key in new[]{"apps","providers"}){typeof(MainWindow).GetMethod("SettingsPage",System.Reflection.BindingFlags.NonPublic|System.Reflection.BindingFlags.Instance)!.Invoke(window,new object[]{key});window.UpdateLayout();string text=string.Join("\n",DualTree(window).OfType<System.Windows.Controls.TextBlock>().Select(x=>x.Text));Check(key=="apps"?text.Contains("Напрямую")&&text.Contains("Через VPN"):text.Contains("Напомнить за 3 дня")&&text.Contains("Пинг после обновления"),"Windows detail includes requested "+key+" controls");capture("043-"+key);}
        typeof(MainWindow).GetMethod("BackupDialog",System.Reflection.BindingFlags.NonPublic|System.Reflection.BindingFlags.Instance)!.Invoke(window,null);window.UpdateLayout();Check(DualTree(window).OfType<System.Windows.Controls.Button>().Any(b=>b.Content?.ToString()=="Показать QR"),"Windows backup exposes encrypted QR transfer");capture("043-backup");
    }
}
