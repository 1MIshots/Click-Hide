using System;
using System.IO.Pipes;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Text.Json.Nodes;
using System.Runtime.CompilerServices;

namespace ClickHide;
internal static class Entry
{
    [STAThread]public static int Main(string[] args)
    {
        if(args.Length==4&&(args[0] is "--tunnel-worker" or "--proxy-worker")&&int.TryParse(args[3],out int parent))return Broker.Run(args[1],args[2],parent,args[0]=="--tunnel-worker").GetAwaiter().GetResult();
        if(args.Length==2&&args[0]=="--install-update")return InstallUpdate(args[1]);
        return DesktopEntry.Run(args);
    }
    [MethodImpl(MethodImplOptions.NoInlining)]
    private static int InstallUpdate(string path)=>Installer.Run(path).GetAwaiter().GetResult();
}

// Keep WPF/WinForms type resolution out of the headless tunnel worker's JIT path.
internal static class DesktopEntry
{
    [MethodImpl(MethodImplOptions.NoInlining)]
    internal static int Run(string[] args)
    {
        bool background=args.Length==1&&args[0]=="--background";
        if(!background&&args.Any(a=>a.StartsWith("--",StringComparison.Ordinal)))return 2;
        string pipe="ClickHide.Desktop."+Product.Id.Replace("-","");using Mutex instance=new(true,@"Local\"+pipe,out bool first);string input=background?"":args.FirstOrDefault()??"";
        if(!first){try{using NamedPipeClientStream client=new(".",pipe,PipeDirection.InOut,PipeOptions.CurrentUserOnly);client.Connect(2000);using PipeChannel channel=new(client);channel.Send(new JsonObject{["input"]=input[..Math.Min(input.Length,16384)]}).GetAwaiter().GetResult();}catch{}return 0;}
        try{Application app=new(){ShutdownMode=ShutdownMode.OnMainWindowClose};MainWindow window=new(new Store());try{Shortcuts.StartMenu();Shortcuts.RegisterProtocol(Product.Exe);if(window.ViewState.Preferences.DesktopShortcut)Shortcuts.Desktop(true);}catch(Exception shortcutError){System.IO.File.WriteAllText(System.IO.Path.Combine(Product.Data,"shortcut-error.log"),NativeSession.Redact(shortcutError.Message));}app.MainWindow=window;using CancellationTokenSource lifetime=new();_=Listen(pipe,window,lifetime.Token);app.Exit+=(_,_)=>lifetime.Cancel();window.Loaded+=async(_,_)=>{if(background)_=window.Dispatcher.BeginInvoke(window.Hide,System.Windows.Threading.DispatcherPriority.ApplicationIdle);if(input.Length>0)await window.AcceptInput(input,true);_=Task.Run(async()=>{await Task.Delay(3000);try{Installer.CleanupCompletedJobs();}catch{}});};return app.Run(window);}catch(Exception error){try{System.IO.Directory.CreateDirectory(Product.Data);System.IO.File.WriteAllText(System.IO.Path.Combine(Product.Data,"startup-error.log"),NativeSession.Redact(error.ToString()));}catch{}MessageBox.Show(NativeSession.Redact(error.Message),"ClickHide",MessageBoxButton.OK,MessageBoxImage.Error);return 1;}
    }
    private static async Task Listen(string name,MainWindow window,CancellationToken stop){while(!stop.IsCancellationRequested)try{using NamedPipeServerStream server=new(name,PipeDirection.InOut,1,PipeTransmissionMode.Byte,PipeOptions.Asynchronous|PipeOptions.CurrentUserOnly);await server.WaitForConnectionAsync(stop);using PipeChannel channel=new(server);JsonObject message=await channel.Receive(stop);string input=message.S("input");await window.Dispatcher.InvokeAsync(async()=>{window.Show();window.WindowState=WindowState.Normal;window.Activate();if(input.Length>0)await window.AcceptInput(input[..Math.Min(input.Length,16384)],true);});}catch(OperationCanceledException){break;}catch{}}
}
