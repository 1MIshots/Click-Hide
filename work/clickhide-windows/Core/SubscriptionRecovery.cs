using System;
using System.Collections.Generic;
using System.Linq;

namespace ClickHide;

internal static class SubscriptionRecovery
{
    private static readonly int[] Pauses={30,60,120,300};
    internal static TimeSpan Pause(int attempt,int interval)=>attempt<Pauses.Length
        ?TimeSpan.FromSeconds(Pauses[attempt]):TimeSpan.FromHours(Math.Max(1,interval));

    internal static bool Usable(Subscription subscription)=>
        subscription.Expires<=0||subscription.Expires>DateTimeOffset.UtcNow.ToUnixTimeSeconds();

    internal static Node? Candidate(AppState state,Subscription subscription,Node original,ISet<string> tried)
    {
        if(!state.Subscriptions.Contains(subscription)||!Usable(subscription))return null;
        var current=state.Nodes.Where(node=>node.SubscriptionId==subscription.Id);
        Node? next=current.FirstOrDefault(node=>node.Id==original.Id||node.Name==original.Name)??current.FirstOrDefault();
        if(next!=null&&!tried.Contains(next.Fingerprint))return next;
        return state.LastWorking.TryGetValue(subscription.Id,out Node? fallback)
            &&fallback.SubscriptionId==subscription.Id&&!tried.Contains(fallback.Fingerprint)?fallback:null;
    }
}
