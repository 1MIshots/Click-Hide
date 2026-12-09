using System;
using System.Linq;
using System.Reflection;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using ClickHide;

internal static partial class Tests
{
    static void AppearanceUi(MainWindow window, Store store, Action<string> capture)
    {
        const BindingFlags flags=BindingFlags.Instance|BindingFlags.NonPublic;
        MethodInfo navigate=typeof(MainWindow).GetMethod("Navigate",flags)!;
        MethodInfo settings=typeof(MainWindow).GetMethod("SettingsPage",flags)!;
        Preferences previous=store.State.Preferences;
        string previousAccent=previous.Accent;
        try
        {
            previous.Accent="#123456";
            navigate.Invoke(window,new object[]{1});
            settings.Invoke(window,new object[]{"appearance"});
            window.UpdateLayout();
            TextBox Hex()=>Visuals(window).OfType<TextBox>().Single(box=>box.MaxLength==7);
            Check(Hex().Text=="#123456","Opening appearance retains the exact current custom accent");
            Check(Visuals(window).OfType<Button>().Any(button=>AutomationProperties.GetName(button)=="Предпросмотр кнопки подключения"),
                "Appearance shows the connect button preview");
            Hex().Text="#AA2255";
            Check(store.State.Preferences.Accent=="#123456","Editing HEX keeps the current accent until save");
            Button save=Visuals(window).OfType<Button>().Single(button=>Equals(button.Content,"Готово"));
            save.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
            Check(store.State.Preferences.Accent=="#AA2255","Done stores the exact HEX value");
            settings.Invoke(window,new object[]{"appearance"});
            window.UpdateLayout();
            Check(Hex().Text=="#AA2255","Reopening appearance retains the saved color");
            capture("0416-appearance");
        }
        finally
        {
            previous.Accent=previousAccent;
            store.State.Preferences=previous;
            store.Save();
        }
    }
}
