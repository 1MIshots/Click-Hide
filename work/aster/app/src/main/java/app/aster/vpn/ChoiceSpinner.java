package app.aster.vpn;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Spinner;
import android.widget.SpinnerAdapter;

/** Keeps Spinner selection and state restoration, with ClickHide's own picker. */
final class ChoiceSpinner extends Spinner {
    private final String title;
    private final Drawable arrow;

    ChoiceSpinner(Context context,String title) {
        super(context,Spinner.MODE_DIALOG);
        this.title = title;
        Appearance colors = new Appearance(context,AppSettings.load(context));
        arrow = new Ui.Glyph("chevron-down",colors.muted,dp(16));
        setBackground(new RippleDrawable(ColorStateList.valueOf((colors.accent&0xffffff)|0x22000000),
                Ui.shape(context,colors.field,15,colors.border),null));
        setPaddingRelative(dp(10),0,dp(30),0);
        setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
    }

    @Override public boolean performClick() {
        SpinnerAdapter adapter = getAdapter();
        if (adapter == null || adapter.getCount()==0) return false;
        CharSequence[] labels = new CharSequence[adapter.getCount()];
        for (int i=0;i<labels.length;i++) labels[i]=String.valueOf(adapter.getItem(i));
        Ui.feedback(this);
        new AppDialog(getContext()).setTitle(title)
                .setSingleChoiceItems(labels,getSelectedItemPosition(),(dialog,position)->{
                    setSelection(position);
                    dialog.dismiss();
                }).setNegativeButton("Отмена",null).show();
        return true;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        int size = dp(16), top = (getHeight()-size)/2;
        int left = getLayoutDirection()==LAYOUT_DIRECTION_RTL ? dp(8) : getWidth()-dp(8)-size;
        arrow.setBounds(left,top,left+size,top+size);
        arrow.draw(canvas);
    }

    private int dp(int value) { return Ui.dp(getContext(),value); }
}
