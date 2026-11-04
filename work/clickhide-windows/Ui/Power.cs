using System;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Windows.Threading;
using Microsoft.Win32;
namespace ClickHide;
internal sealed partial class MainWindow
{
    private readonly LockWindow lockWindow=new();private bool sessionLocked,awakeHeld,powerDisposed;
    private readonly DispatcherTimer lockTimer=new(){Interval=TimeSpan.FromSeconds(1)};
    private void SetupPowerPolicy(){sessionLocked=ReadSessionLocked()??false;SystemEvents.SessionSwitch+=SessionChanged;SystemEvents.PowerModeChanged+=PowerChanged;lockTimer.Tick+=async(_,_)=>{bool? current=ReadSessionLocked();if(current.HasValue)sessionLocked=current.Value;if(LockRemaining()==0&&!quitting){Log("Отключение после 5 минут блокировки Windows");await Exit();}else ApplyPowerPolicy();};ApplyPowerPolicy();}
    private long LockRemaining()=>lockWindow.Remaining(Environment.TickCount64,sessionLocked,store.State.Preferences.DisconnectOnLock,vpn.Running||vpn.Busy);
    private void SessionChanged(object sender,SessionSwitchEventArgs args){Dispatcher.BeginInvoke(()=>{if(closed)return;if(args.Reason==SessionSwitchReason.SessionLock)sessionLocked=true;else if(args.Reason==SessionSwitchReason.SessionUnlock)sessionLocked=false;else sessionLocked=ReadSessionLocked()??sessionLocked;ApplyPowerPolicy();});}
    private void PowerChanged(object sender,PowerModeChangedEventArgs args){if(args.Mode==PowerModes.Resume)Dispatcher.BeginInvoke(()=>{if(closed)return;sessionLocked=ReadSessionLocked()??sessionLocked;ApplyPowerPolicy();});}
    private void ApplyPowerPolicy(){if(preview||closed||powerDisposed)return;bool keep=store.State.Preferences.KeepAwake&&vpn.Running;if(keep!=awakeHeld){uint result=SetThreadExecutionState(0x80000000u|(keep?1u:0u));if(result!=0)awakeHeld=keep;else Log("Предупреждение: Windows не разрешила изменить режим сна");}LockRemaining();bool watch=sessionLocked&&store.State.Preferences.DisconnectOnLock&&(vpn.Running||vpn.Busy);if(watch)lockTimer.Start();else lockTimer.Stop();}
    private void DisposePowerPolicy(){powerDisposed=true;SystemEvents.SessionSwitch-=SessionChanged;SystemEvents.PowerModeChanged-=PowerChanged;lockTimer.Stop();if(awakeHeld){SetThreadExecutionState(0x80000000u);awakeHeld=false;}}
    // WTSINFOEX level 1: level DWORD + alignment, sessionId/state DWORDs, SessionFlags LONG.
    internal static bool? ReadSessionLocked(){IntPtr data=IntPtr.Zero;try{if(!WTSQuerySessionInformation(IntPtr.Zero,Process.GetCurrentProcess().SessionId,25,out data,out int bytes)||bytes<20||Marshal.ReadInt32(data)!=1)return null;int flags=Marshal.ReadInt32(data,16);return flags==0?true:flags==1?false:null;}finally{if(data!=IntPtr.Zero)WTSFreeMemory(data);}}
    [DllImport("kernel32.dll")]private static extern uint SetThreadExecutionState(uint flags);
    [DllImport("wtsapi32.dll",EntryPoint="WTSQuerySessionInformationW")]private static extern bool WTSQuerySessionInformation(IntPtr server,int session,int info,out IntPtr data,out int bytes);
    [DllImport("wtsapi32.dll")]private static extern void WTSFreeMemory(IntPtr memory);
}
