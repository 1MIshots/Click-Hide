using System;
using System.ComponentModel;
using System.Runtime.InteropServices;

namespace ClickHide;

internal static class LoopbackListener
{
    // Windows MIB_TCPTABLE_OWNER_PID, IPv4 only. Ports use network byte order.
    private const int AfInet=2,OwnerPidListener=3,InsufficientBuffer=122;
    [StructLayout(LayoutKind.Sequential)]
    private struct Row
    {
        public uint State,LocalAddress,LocalPort,RemoteAddress,RemotePort,Pid;
    }

    [DllImport("iphlpapi.dll")]
    private static extern int GetExtendedTcpTable([Out] byte[] table,ref int size,bool ordered,
        int family,int tableClass,int reserved);

    internal static bool OwnedBy(int port,int pid)
    {
        int size=8192;
        for(int attempt=0;attempt<4;attempt++){
            byte[] table=new byte[size];
            int result=GetExtendedTcpTable(table,ref size,false,AfInet,OwnerPidListener,0);
            if(result==InsufficientBuffer)continue;
            if(result!=0)throw new Win32Exception(result);
            int count=BitConverter.ToInt32(table);
            var rows=MemoryMarshal.Cast<byte,Row>(table.AsSpan(sizeof(int)));
            uint networkPort=System.Buffers.Binary.BinaryPrimitives.ReverseEndianness((ushort)port);
            foreach(ref readonly var row in rows[..count])
                if(row.Pid==pid && row.LocalAddress==0x0100007f && (row.LocalPort&0xffff)==networkPort)return true;
            return false;
        }
        return false;
    }
}
