using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Markup;
using Microsoft.Win32;

namespace ClickHide;

internal sealed partial class MainWindow
{
    private Task<IReadOnlyList<InstalledApp>>? installedPrograms;

    private void PickPrograms(string title,Action<IReadOnlyList<string>> add)
    {
        Sheet sheet=new(this,p,title);
        TextBox search=U.Field("");
        AutomationProperties.SetName(search,"Поиск установленной программы");
        sheet.Body.Children.Add(U.Text("Поиск по названию, файлу EXE или пути",13,p.Muted));
        sheet.Body.Children.Add(search);
        U.Gap(sheet.Body,10);
        TextBlock status=U.Text("Ищем установленные программы…",13,p.Muted);
        sheet.Body.Children.Add(status);
        ListBox results=new(){MaxHeight=345,MinHeight=80,SelectionMode=SelectionMode.Extended,
            Background=p.Card,Foreground=p.Text,HorizontalContentAlignment=HorizontalAlignment.Stretch,BorderThickness=new(0)};
        ScrollViewer.SetHorizontalScrollBarVisibility(results,ScrollBarVisibility.Disabled);
        AutomationProperties.SetName(results,"Установленные программы");
        results.ItemTemplate=(DataTemplate)XamlReader.Parse("""
            <DataTemplate xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation">
              <StackPanel Margin="8,5" ToolTip="{Binding Path}">
                <TextBlock Text="{Binding Name}" FontSize="14" TextTrimming="CharacterEllipsis"/>
                <TextBlock Text="{Binding Path}" FontSize="11" Opacity=".7" TextTrimming="CharacterEllipsis"/>
              </StackPanel>
            </DataTemplate>
            """);
        sheet.Body.Children.Add(results);
        IReadOnlyList<InstalledApp>? all=null;
        void Filter()
        {
            if(all==null)return;
            string query=search.Text.Trim();
            var matches=all.Where(app=>app.Name.Contains(query,StringComparison.CurrentCultureIgnoreCase)
                ||app.Path.Contains(query,StringComparison.OrdinalIgnoreCase)).ToArray();
            results.ItemsSource=matches;
            results.Visibility=matches.Length>0?Visibility.Visible:Visibility.Collapsed;
            status.Text=matches.Length>0?$"Найдено программ: {matches.Length}"
                :"Ничего не найдено. Укажите EXE или запустите программу и откройте список снова.";
        }

        search.TextChanged+=(_,_)=>Filter();
        sheet.Body.Children.Add(U.Button("Указать файл EXE",()=>{
            OpenFileDialog file=new(){Filter="Программы Windows|*.exe",Multiselect=true};
            if(file.ShowDialog(this)!=true)return;
            add(file.FileNames);
            sheet.Close();
        },p));
        Button apply=sheet.Primary("Добавить выбранные",()=>{
            add(results.SelectedItems.OfType<InstalledApp>().Select(app=>app.Path).ToArray());
            sheet.Close();
        });
        apply.IsEnabled=false;
        results.SelectionChanged+=(_,_)=>apply.IsEnabled=results.SelectedItems.Count>0;
        sheet.ShowDialog();
        Task<IReadOnlyList<InstalledApp>> discovery=installedPrograms=installedPrograms is {IsCompleted:false}
            ?installedPrograms:Task.Run(InstalledApps.Discover);
        Perform(async()=>{
            try{
                IReadOnlyList<InstalledApp> found=await discovery;
                await Dispatcher.InvokeAsync(()=>{all=found;Filter();});
            }catch(Exception error)when(error is not OperationCanceledException){
                await Dispatcher.InvokeAsync(()=>status.Text="Не удалось загрузить список. Можно указать файл EXE.");
            }
        });
    }

    private Action ProgramRoutes(StackPanel container,List<string> selected,List<string> other,CheckBox enabled,string title,Action updateOther)
    {
        StackPanel entries=new();
        container.Children.Add(entries);
        void Render()
        {
            entries.Children.Clear();
            if(selected.Count==0)entries.Children.Add(U.Text("Список пуст",12,p.Muted));
            foreach(string path in selected){
                Button remove=U.Button("Убрать",()=>{selected.Remove(path);Render();},p);
                AutomationProperties.SetName(remove,"Убрать "+Path.GetFileName(path));
                TextBlock app=U.Text(Path.GetFileName(path),13,p.Text,true);
                app.ToolTip=path;
                entries.Children.Add(U.Pair(app,remove));
                U.Gap(entries,4);
            }
        }
        container.Children.Add(U.Button(title,()=>PickPrograms(title,items=>{
            foreach(string item in items.Select(AppRules.Normalize)){
                other.RemoveAll(path=>string.Equals(path,item,StringComparison.OrdinalIgnoreCase));
                if(!selected.Contains(item,StringComparer.OrdinalIgnoreCase))selected.Add(item);
            }
            if(items.Count>0)enabled.IsChecked=true;
            Render();
            updateOther();
        }),p));
        Render();
        return Render;
    }
}
