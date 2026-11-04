package app.aster.vpn;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.service.quicksettings.TileService;

/** SystemUI opens this activity when the user holds the ClickHide tile. */
public final class VpnTileHomeActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (TileService.ACTION_QS_TILE_PREFERENCES.equals(getIntent().getAction())) {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("showHome", true));
        }
        finish();
    }
}
