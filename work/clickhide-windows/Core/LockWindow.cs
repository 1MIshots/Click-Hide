namespace ClickHide;
internal sealed class LockWindow
{
    public const long Delay=300000;private long since=-1;
    public long Remaining(long now,bool locked,bool enabled,bool active){if(!locked||!enabled||!active){since=-1;return Delay;}if(since<0)since=now;return System.Math.Max(0,Delay-(now-since));}
}
