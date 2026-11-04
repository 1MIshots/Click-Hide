using System.Diagnostics;
using System.Text.Json;
using ClickHide;

internal static partial class Tests
{
    // Fresh-process diagnostic: no UAC, TUN, real subscription or external request.
    static async Task<int> WorkerMemory(string label)
    {
        int rejected=Entry.Main(new[]{"--tunnel-worker","invalid","invalid","0"});
        await using(NativeSession native=new(_=>{}))
        {
            Node node=Parser.Parse("anytls://synthetic@127.0.0.1:9443?sni=localhost#Memory%20fixture")[0];
            await native.StartAsync(node,new Preferences{RuDirect=false},false,CancellationToken.None);
            await Task.Delay(1000);
            using Process process=Process.GetCurrentProcess();process.Refresh();
            string[] ui=AppDomain.CurrentDomain.GetAssemblies().Select(a=>a.GetName().Name??"").Where(n=>n.StartsWith("Presentation")||n=="System.Windows.Forms").Order().ToArray();
            string json=JsonSerializer.Serialize(new{label,rejected,workingSet=process.WorkingSet64,privateBytes=process.PrivateMemorySize64,managedBytes=GC.GetTotalMemory(false),uiAssemblies=ui},new JsonSerializerOptions{WriteIndented=true});
            File.WriteAllText(Path.Combine(Root,"worker-memory-"+label+".json"),json);Console.WriteLine(json);
            if(label!="before"&&ui.Length!=0)throw new Exception("Headless worker loaded desktop UI assemblies");
        }
        return 0;
    }
}
