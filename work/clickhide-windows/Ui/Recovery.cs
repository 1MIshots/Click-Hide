using System;
using System.Linq;
using System.Collections.Generic;
using System.Net.NetworkInformation;
using System.Threading;
using System.Threading.Tasks;

namespace ClickHide;

internal sealed partial class MainWindow
{
    private CancellationTokenSource? recovery;
    private bool recoveryPending;

    private void CancelRecovery()
    {
        recovery?.Cancel();
        recovery=null;
        recoveryPending=false;
    }

    private bool CanCheck(Subscription sub)=>store.State.Subscriptions.Contains(sub)
        &&store.State.Preferences.AutoRefresh&&sub.RefreshHours>0;

    private async Task<bool> RefreshForRecovery(Subscription sub)
    {
        try{await Refresh(sub,automatic:true);return true;}
        catch(SubscriptionDenied){throw;}
        catch(Exception){return false;}
    }

    private async Task<bool> ProbeRecovery(Node node,CancellationToken token)
    {
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(token);
        limit.CancelAfter(TimeSpan.FromSeconds(12));
        Preferences settings=System.Text.Json.JsonSerializer.Deserialize<Preferences>(
            System.Text.Json.JsonSerializer.Serialize(store.State.Preferences,Product.Json),Product.Json)!;
        settings.PingType="HEAD";
        settings.ProxyPingTimeout=5000;
        return await Probe.Measure(node,settings,limit.Token)>0;
    }

    private async Task WaitForConnectionFailure(Node node,CancellationToken token)
    {
        while(vpn.Running&&vpn.ActiveId==node.Id){
            await Task.Delay(TimeSpan.FromSeconds(90),token);
            if(!vpn.Running||vpn.ActiveId!=node.Id)return;
            if(IsVisible&&WindowState!=System.Windows.WindowState.Minimized&&!await ProbeRecovery(node,token))return;
        }
    }

    private async Task WatchSubscription(Node original,Subscription sub,Task<bool>? initialRefresh,
        bool started,CancellationTokenSource request)
    {
        CancellationToken token=request.Token;
        using SemaphoreSlim changed=new(0,1);
        void NetworkChanged(object? sender,EventArgs args){
            try{changed.Release();}catch(SemaphoreFullException){}catch(ObjectDisposedException){}
        }
        NetworkChange.NetworkAddressChanged+=NetworkChanged;
        try{
            if(started&&await ProbeRecovery(original,token)){
                token.ThrowIfCancellationRequested();
                store.RememberWorking(sub,original);
                if(initialRefresh!=null){await initialRefresh;initialRefresh=null;}
                await WaitForConnectionFailure(original,token);
            }
            token.ThrowIfCancellationRequested();
            recoveryPending=true;
            UpdateHero();
            HashSet<string> tried=new(){original.Fingerprint};
            int attempt=0;
            Node? workingFallback=null;
            DateTimeOffset checkFallbackAt=DateTimeOffset.MinValue;
            while(store.State.Subscriptions.Contains(sub)){
                token.ThrowIfCancellationRequested();
                if(!IsVisible||WindowState==System.Windows.WindowState.Minimized){
                    await Task.Delay(TimeSpan.FromSeconds(30),token);
                    continue;
                }
                if(workingFallback!=null&&DateTimeOffset.UtcNow>=checkFallbackAt){
                    checkFallbackAt=DateTimeOffset.UtcNow.AddSeconds(90);
                    if(!vpn.Running||vpn.ActiveId!=workingFallback.Id||!await ProbeRecovery(workingFallback,token)){
                        workingFallback=null;
                        recoveryPending=true;
                        UpdateHero();
                    }
                }
                Task<bool>? refresh=initialRefresh;
                initialRefresh=null;
                if(refresh==null&&CanCheck(sub))refresh=RefreshForRecovery(sub);
                Node? candidate=workingFallback!=null?null:SubscriptionRecovery.Candidate(store.State,sub,original,tried);
                if(candidate==null&&refresh!=null){
                    await refresh;
                    refresh=null;
                    token.ThrowIfCancellationRequested();
                    if(workingFallback==null)candidate=SubscriptionRecovery.Candidate(store.State,sub,original,tried);
                }
                if(candidate!=null){
                    tried.Add(candidate.Fingerprint);
                    if(await ProbeRecovery(candidate,token)){
                        token.ThrowIfCancellationRequested();
                        // The list can change while the isolated health check is running.
                        Node? replacement=SubscriptionRecovery.Candidate(store.State,sub,original,
                            new HashSet<string>(tried.Where(key=>key!=candidate.Fingerprint)));
                        if(replacement?.Fingerprint==candidate.Fingerprint){
                            bool cachedOnly=!store.State.Nodes.Any(node=>node.SubscriptionId==sub.Id&&node.Fingerprint==candidate.Fingerprint);
                            try{
                                await connectionQueue!.Request(candidate);
                                token.ThrowIfCancellationRequested();
                                if(vpn.Running&&vpn.ActiveId==candidate.Id){
                                    store.RememberWorking(sub,candidate);
                                    recoveryPending=false;
                                    UpdateHero();
                                    if(!cachedOnly){
                                        if(refresh!=null)await refresh;
                                        await WaitForConnectionFailure(candidate,token);
                                        token.ThrowIfCancellationRequested();
                                        recoveryPending=true;
                                        UpdateHero();
                                        tried.Clear();
                                        tried.Add(candidate.Fingerprint);
                                        attempt=0;
                                        continue;
                                    }
                                    workingFallback=candidate;
                                    checkFallbackAt=DateTimeOffset.UtcNow.AddSeconds(90);
                                }
                            }catch(OperationCanceledException)when(token.IsCancellationRequested){throw;}
                            catch(Exception error){Log("Ошибка повторного подключения: "+error.Message);}
                        }
                    }
                }
                if(refresh!=null)await refresh;
                if(!CanCheck(sub)){if(workingFallback==null)Hint("Связь недоступна · обновите подписку вручную",true);return;}
                Hint(workingFallback!=null?"Подключено по сохранённому ключу · подписка проверяется":"Связь недоступна · повторим проверку подписки");
                TimeSpan delay=SubscriptionRecovery.Pause(attempt++,sub.RefreshHours);
                // Allow a genuine network change to accelerate the retry, with a floor for address churn.
                await Task.Delay(TimeSpan.FromSeconds(15),token);
                if(await changed.WaitAsync(delay-TimeSpan.FromSeconds(15),token))tried.Clear();
            }
        }catch(OperationCanceledException)when(token.IsCancellationRequested){}
        catch(SubscriptionDenied){if(!token.IsCancellationRequested)Hint("Проверьте доступ к подписке",true);}
        catch(Exception error){if(!token.IsCancellationRequested)Log("Ошибка восстановления подключения: "+error.Message);}
        finally{
            NetworkChange.NetworkAddressChanged-=NetworkChanged;
            if(ReferenceEquals(recovery,request)){recovery=null;recoveryPending=false;if(!closed)UpdateHero();}
            request.Dispose();
        }
    }
}
