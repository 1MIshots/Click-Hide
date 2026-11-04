using System;
using System.Collections;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.Win32.SafeHandles;

namespace ClickHide;

// Create suspended, attach our Job Object, then resume. Native children never escape
// ownership between Process.Start and assignment. Every console is separate and hidden.
internal sealed class ProcessGroup:IDisposable
{
    private IntPtr job;private readonly List<NativeChild> children=new();private readonly object childrenGate=new();private bool closing;
    public IReadOnlyList<NativeChild> Children{get{lock(childrenGate)return children.ToArray();}}
    public ProcessGroup(){job=CreateJobObject(IntPtr.Zero,null);if(job==IntPtr.Zero)throw new Win32Exception();JobExtended limits=new();limits.Basic.LimitFlags=0x2000;if(!SetInformationJobObject(job,9,ref limits,(uint)Marshal.SizeOf<JobExtended>()))throw new Win32Exception();}
    public NativeChild Start(string executable,IEnumerable<string> args,string workingDirectory,Dictionary<string,string>? variables=null)
    {
        if(closing)throw new OperationCanceledException();SecurityAttributes attributes=new(){Length=Marshal.SizeOf<SecurityAttributes>(),Inherit=true};IntPtr read=IntPtr.Zero,write=IntPtr.Zero,nul=IntPtr.Zero,env=IntPtr.Zero;ProcessInformation info=default;
        try{
            if(!CreatePipe(out read,out write,ref attributes,0)||!SetHandleInformation(read,1,0))throw new Win32Exception();nul=CreateFile("NUL",0x80000000,3,ref attributes,3,0,IntPtr.Zero);if(nul==new IntPtr(-1))throw new Win32Exception();
            StartupInfo startup=new(){Size=Marshal.SizeOf<StartupInfo>(),Flags=0x101,ShowWindow=0,StdOutput=write,StdError=write,StdInput=nul};
            SortedDictionary<string,string> environment=new(StringComparer.OrdinalIgnoreCase);foreach(DictionaryEntry entry in Environment.GetEnvironmentVariables())environment[(string)entry.Key]=(string)entry.Value!;if(variables!=null)foreach(var pair in variables)environment[pair.Key]=pair.Value;env=Marshal.StringToHGlobalUni(string.Join('\0',environment.Select(p=>p.Key+"="+p.Value))+"\0\0");
            StringBuilder command=new(string.Join(" ",new[]{executable}.Concat(args).Select(Quote)));
            if(!CreateProcess(executable,command,IntPtr.Zero,IntPtr.Zero,true,0x4|0x10|0x400,env,workingDirectory,ref startup,out info))throw new Win32Exception(Marshal.GetLastWin32Error());
            if(!AssignProcessToJobObject(job,info.Process)){TerminateProcess(info.Process,1);throw new Win32Exception(Marshal.GetLastWin32Error());}
            Process process=Process.GetProcessById((int)info.ProcessId);NativeChild child=new(process,new FileStream(new SafeFileHandle(read,true),FileAccess.Read));read=IntPtr.Zero;lock(childrenGate)children.Add(child);
            if(ResumeThread(info.Thread)==uint.MaxValue)throw new Win32Exception();return child;
        }finally{if(info.Thread!=IntPtr.Zero)CloseHandle(info.Thread);if(info.Process!=IntPtr.Zero)CloseHandle(info.Process);if(read!=IntPtr.Zero)CloseHandle(read);if(write!=IntPtr.Zero)CloseHandle(write);if(nul!=IntPtr.Zero&&nul!=new IntPtr(-1))CloseHandle(nul);if(env!=IntPtr.Zero)Marshal.FreeHGlobal(env);}
    }
    internal static string Quote(string arg){if(arg.Contains('\0'))throw new ArgumentException("Invalid process argument");if(arg.Length>0&&!arg.Any(c=>char.IsWhiteSpace(c)||c=='"'))return arg;StringBuilder b=new("\"");int slashes=0;foreach(char c in arg){if(c=='\\'){slashes++;continue;}if(c=='"')b.Append('\\',slashes*2+1).Append('"');else b.Append('\\',slashes).Append(c);slashes=0;}return b.Append('\\',slashes*2).Append('"').ToString();}
    public async Task StopAsync(){if(closing)return;closing=true;foreach(NativeChild child in Children.Reverse())await child.StopAsync();Dispose();}
    public void Dispose(){closing=true;if(job!=IntPtr.Zero){CloseHandle(job);job=IntPtr.Zero;}foreach(var child in Children)child.Dispose();}
    [StructLayout(LayoutKind.Sequential)]private struct SecurityAttributes{public int Length;public IntPtr Descriptor;[MarshalAs(UnmanagedType.Bool)]public bool Inherit;}
    [StructLayout(LayoutKind.Sequential,CharSet=CharSet.Unicode)]private struct StartupInfo{public int Size;public string? Reserved,Desktop,Title;public int X,Y,XSize,YSize,XCount,YCount,Fill,Flags;public short ShowWindow,Reserved2;public IntPtr ReservedPointer,StdInput,StdOutput,StdError;}
    [StructLayout(LayoutKind.Sequential)]private struct ProcessInformation{public IntPtr Process,Thread;public uint ProcessId,ThreadId;}
    [StructLayout(LayoutKind.Sequential)]private struct JobBasic{public long ProcessTime,JobTime;public uint LimitFlags;public UIntPtr MinWorking,MaxWorking;public uint Active;public UIntPtr Affinity;public uint Priority,Scheduling;}
    [StructLayout(LayoutKind.Sequential)]private struct IoCounters{public ulong ReadOps,WriteOps,OtherOps,ReadBytes,WriteBytes,OtherBytes;}
    [StructLayout(LayoutKind.Sequential)]private struct JobExtended{public JobBasic Basic;public IoCounters Io;public UIntPtr ProcessMemory,JobMemory,PeakProcessMemory,PeakJobMemory;}
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]private static extern IntPtr CreateJobObject(IntPtr attributes,string? name);
    [DllImport("kernel32.dll",SetLastError=true)]private static extern bool SetInformationJobObject(IntPtr job,int type,ref JobExtended info,uint length);
    [DllImport("kernel32.dll",SetLastError=true)]private static extern bool AssignProcessToJobObject(IntPtr job,IntPtr process);
    [DllImport("kernel32.dll",SetLastError=true)]private static extern bool CreatePipe(out IntPtr read,out IntPtr write,ref SecurityAttributes attrs,uint size);
    [DllImport("kernel32.dll",SetLastError=true)]private static extern bool SetHandleInformation(IntPtr handle,uint mask,uint flags);
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]private static extern IntPtr CreateFile(string name,uint access,uint share,ref SecurityAttributes attrs,uint creation,uint flags,IntPtr template);
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]private static extern bool CreateProcess(string app,StringBuilder command,IntPtr processAttrs,IntPtr threadAttrs,bool inherit,uint flags,IntPtr env,string directory,ref StartupInfo startup,out ProcessInformation info);
    [DllImport("kernel32.dll")]private static extern bool CloseHandle(IntPtr handle);
    [DllImport("kernel32.dll")]private static extern uint ResumeThread(IntPtr thread);
    [DllImport("kernel32.dll")]private static extern bool TerminateProcess(IntPtr process,uint code);
}
internal sealed class NativeChild:IDisposable
{
    public Process Process{get;}public StreamReader Output{get;}private static readonly SemaphoreSlim ConsoleAccess=new(1);
    public NativeChild(Process process,Stream output){Process=process;Output=new StreamReader(output,Encoding.UTF8,true,4096);}
    public bool Alive{get{try{return !Process.HasExited;}catch{return false;}}}
    public async Task StopAsync(){if(!Alive)return;await ConsoleAccess.WaitAsync();try{if(AttachConsole((uint)Process.Id)){SetConsoleCtrlHandler(IntPtr.Zero,true);try{GenerateConsoleCtrlEvent(0,0);using var timeout=new CancellationTokenSource(5000);try{await Process.WaitForExitAsync(timeout.Token);}catch(OperationCanceledException){}}finally{FreeConsole();SetConsoleCtrlHandler(IntPtr.Zero,false);}}if(Alive){try{Process.Kill();await Process.WaitForExitAsync();}catch{}}}finally{ConsoleAccess.Release();}}
    public void Dispose(){Output.Dispose();Process.Dispose();}
    [DllImport("kernel32.dll")]private static extern bool AttachConsole(uint pid);
    [DllImport("kernel32.dll")]private static extern bool FreeConsole();
    [DllImport("kernel32.dll")]private static extern bool GenerateConsoleCtrlEvent(uint type,uint group);
    [DllImport("kernel32.dll")]private static extern bool SetConsoleCtrlHandler(IntPtr handler,bool add);
}
