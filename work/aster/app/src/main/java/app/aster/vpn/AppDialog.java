package app.aster.vpn;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckedTextView;
import android.widget.ListView;
import android.widget.TextView;

/** Shared appearance for app-owned menus, forms and confirmations. */
final class AppDialog extends AlertDialog.Builder {
    private final Appearance colors;
    private int dangerIndex = -1;

    AppDialog(Context context) {
        this(context,new Appearance(context,AppSettings.load(context)));
    }

    private AppDialog(Context context,Appearance colors) {
        super(context,colors.light ? android.R.style.Theme_Material_Light_Dialog_Alert
                : android.R.style.Theme_Material_Dialog_Alert);
        this.colors = colors;
    }

    AppDialog dangerItem(int index) {
        dangerIndex = index;
        return this;
    }

    @Override public AppDialog setTitle(CharSequence title) {
        TextView heading = Ui.text(getContext(),title.toString(),21,colors.text);
        heading.setTypeface(null,Typeface.BOLD);
        if (Build.VERSION.SDK_INT>=28) heading.setAccessibilityHeading(true);
        heading.setPadding(dp(20),dp(18),dp(20),dp(12));
        super.setCustomTitle(heading);
        return this;
    }

    @Override public AppDialog setItems(CharSequence[] items,DialogInterface.OnClickListener listener) {
        super.setAdapter(rows(items,-1),listener);
        return this;
    }

    @Override public AppDialog setSingleChoiceItems(CharSequence[] items,int checked,DialogInterface.OnClickListener listener) {
        super.setSingleChoiceItems(rows(items,checked),checked,listener);
        return this;
    }

    @Override public AlertDialog create() {
        AlertDialog dialog = super.create();
        dialog.getWindow().setWindowAnimations(R.style.DialogMotion);
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(
                Ui.shape(getContext(),colors.card,26,colors.border),dp(20),dp(10),dp(20),dp(10)));
        View decor = dialog.getWindow().getDecorView();
        decor.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v,int l,int t,int r,int b,int oldL,int oldT,int oldR,int oldB) {
                decor.removeOnLayoutChangeListener(this);
                TextView message = dialog.findViewById(android.R.id.message);
                if (message != null) message.setTextColor(colors.text);
                Ui.polish(decor,colors,false);
                for (int id : new int[]{DialogInterface.BUTTON_POSITIVE,DialogInterface.BUTTON_NEGATIVE,DialogInterface.BUTTON_NEUTRAL}) {
                    TextView button = dialog.getButton(id);
                    if (button != null) {
                        button.setAllCaps(false);
                        button.setTextColor(id==DialogInterface.BUTTON_POSITIVE?colors.accent:colors.muted);
                    }
                }
                ListView list = dialog.getListView();
                if (list != null) {
                    list.setDivider(null);
                    list.setClipToPadding(false);
                    list.setPadding(dp(12),dp(2),dp(12),dp(10));
                    list.setSelector(android.R.color.transparent);
                }
            }
        });
        return dialog;
    }

    @Override public AlertDialog show() {
        AlertDialog dialog = create();
        dialog.show();
        return dialog;
    }

    private BaseAdapter rows(CharSequence[] items,int checked) {
        return new BaseAdapter() {
            @Override public int getCount() { return items.length; }
            @Override public CharSequence getItem(int position) { return items[position]; }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position,View recycled,ViewGroup parent) {
                CheckedTextView row = recycled instanceof CheckedTextView
                        ? (CheckedTextView)recycled : new CheckedTextView(parent.getContext());
                boolean selected = position==checked;
                int color = position==dangerIndex ? (colors.light?0xffad3642:0xffffa0a8)
                        : selected ? colors.accent : colors.text;
                row.setText(items[position]);
                row.setTextColor(color);
                row.setTextSize(15);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinHeight(dp(52));
                row.setPadding(dp(14),dp(10),dp(14),dp(10));
                row.setChecked(selected);
                row.setCheckMarkDrawable(selected?new Ui.Glyph("check",color,dp(20)):null);
                row.setBackground(new RippleDrawable(ColorStateList.valueOf((colors.accent&0xffffff)|0x22000000),
                        Ui.shape(getContext(),selected?colors.selected:colors.card,16,0),null));
                return row;
            }
        };
    }

    private int dp(int value) { return Ui.dp(getContext(),value); }
}
