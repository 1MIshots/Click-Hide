package app.aster.vpn;
import android.app.Instrumentation;
import android.os.Bundle;
public final class IdentityLifecycleTest extends Instrumentation {
    private String expected;private boolean seedLegacy;
    public void onCreate(Bundle args){super.onCreate(args);expected=args==null?null:args.getString("expected");seedLegacy=args!=null&&args.getString("seedLegacy","false").equals("true");start();}
    public void onStart(){Bundle result=new Bundle();try{ClientIdentity.initialize(getTargetContext());if(seedLegacy){org.json.JSONObject binding=ClientIdentity.binding(getTargetContext());if(binding==null||!ClientIdentity.restoreBinding(getTargetContext(),binding.put("hwid",java.util.UUID.randomUUID().toString())))throw new Exception("Legacy fixture identity unavailable");}String id=ClientIdentity.get().hwid;if(expected!=null&&!expected.equals(id))throw new Exception("Reinstall identity changed");result.putString("stream","IDENTITY="+id+"\nPASS "+(seedLegacy?"Legacy identity fixture prepared":expected==null?"Clean install has a scoped HWID":"Uninstall/reinstall retains the expected HWID")+"\n");finish(-1,result);}catch(Exception failure){result.putString("stream","FAILED "+failure+"\n");finish(1,result);}}
}
