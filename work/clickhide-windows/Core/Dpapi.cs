using System;
using System.ComponentModel;
using System.Runtime.InteropServices;

namespace ClickHide;
internal static class Dpapi
{
    [StructLayout(LayoutKind.Sequential)]private struct Blob{public int Size;public IntPtr Data;}
    [DllImport("crypt32.dll",SetLastError=true,CharSet=CharSet.Unicode)]private static extern bool CryptProtectData(ref Blob input,string? description,IntPtr entropy,IntPtr reserved,IntPtr prompt,int flags,out Blob output);
    [DllImport("crypt32.dll",SetLastError=true)]private static extern bool CryptUnprotectData(ref Blob input,IntPtr description,IntPtr entropy,IntPtr reserved,IntPtr prompt,int flags,out Blob output);
    [DllImport("kernel32.dll")]private static extern IntPtr LocalFree(IntPtr pointer);
    public static byte[] Protect(byte[] value)=>Run(value,true);public static byte[] Unprotect(byte[] value)=>Run(value,false);
    private static byte[] Run(byte[] value,bool protect){Blob input=new(){Size=value.Length,Data=Marshal.AllocHGlobal(value.Length)},output=default;try{Marshal.Copy(value,0,input.Data,value.Length);bool ok=protect?CryptProtectData(ref input,"ClickHide",IntPtr.Zero,IntPtr.Zero,IntPtr.Zero,1,out output):CryptUnprotectData(ref input,IntPtr.Zero,IntPtr.Zero,IntPtr.Zero,IntPtr.Zero,1,out output);if(!ok)throw new Win32Exception(Marshal.GetLastWin32Error());byte[] result=new byte[output.Size];Marshal.Copy(output.Data,result,0,result.Length);return result;}finally{Marshal.Copy(new byte[value.Length],0,input.Data,value.Length);Marshal.FreeHGlobal(input.Data);if(output.Data!=IntPtr.Zero)LocalFree(output.Data);}}
}
