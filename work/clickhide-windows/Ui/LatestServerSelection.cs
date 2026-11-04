using System;
using System.Threading.Tasks;

namespace ClickHide;
// UI-thread queue: rapid selection replaces only the pending target, never the in-flight operation.
internal sealed class LatestServerSelection
{
    private Node? pending;private bool processing;private readonly Func<Node,Task> connect;private readonly Action<Exception> skippedError;
    public LatestServerSelection(Func<Node,Task> connect,Action<Exception> skippedError){this.connect=connect;this.skippedError=skippedError;}
    public void Clear()=>pending=null;
    public async Task Request(Node node)
    {
        pending=node;if(processing)return;processing=true;
        try
        {
            while(pending!=null)
            {
                Node target=pending;pending=null;
                try{await connect(target);}
                catch(Exception error){if(pending==null)throw;skippedError(error);}
            }
        }
        finally{processing=false;}
    }
}
