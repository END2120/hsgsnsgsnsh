package end2120.halleffect.bridge.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.util.Map;

public final class MainActivity extends AppCompatActivity {
	private static final int[] METHOD_BUTTONS = {R.id.method_auto, R.id.method_root, R.id.method_usb};

	private Prefs prefs;
	private BridgeService service;
	private KeysView keys;
	private boolean visible;

	private final ServiceConnection connection = new ServiceConnection() {
		@Override
		public void onServiceConnected(ComponentName name, IBinder binder) {
			service = ((BridgeService.Local) binder).service();
			service.onChange = MainActivity.this::refresh;
			keys.setSource(new KeysView.Source() {
				@Override
				public float depth(int usage) {
					return service == null ? 0f : service.depth(usage);
				}

				@Override
				public int travel(int usage) {
					return service == null ? 0 : service.travel(usage);
				}
			});
			refresh();
		}

		@Override
		public void onServiceDisconnected(ComponentName name) {
			service = null;
			refresh();
		}
	};

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		setContentView(R.layout.main);
		View root = findViewById(R.id.root);
		ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
			Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
			v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
			return WindowInsetsCompat.CONSUMED;
		});
		prefs = new Prefs(this);
		keys = findViewById(R.id.keys);
		findViewById(R.id.power).setOnClickListener(v -> toggle());
		findViewById(R.id.allow).setOnClickListener(v -> answer(true));
		findViewById(R.id.deny).setOnClickListener(v -> answer(false));
		findViewById(R.id.battery).setOnClickListener(v -> askBattery());
		findViewById(R.id.forget).setOnClickListener(v -> {
			if (service != null) service.forgetClients();
			else prefs.forgetClients();
			refresh();
		});
		MaterialButtonToggleGroup method = findViewById(R.id.method);
		method.check(METHOD_BUTTONS[prefs.method()]);
		method.addOnButtonCheckedListener((group, id, checked) -> {
			if (!checked) return;
			for (int i = 0; i < METHOD_BUTTONS.length; i++) if (METHOD_BUTTONS[i] == id) prefs.setMethod(i);
			refresh();
			if (service != null && service.isRunning()) {
				service.restart();
				getWindow().getDecorView().postDelayed(this::preview, 600);
			}
		});
	}

	@Override
	protected void onStart() {
		super.onStart();
		visible = true;
		bindService(new Intent(this, BridgeService.class), connection, Context.BIND_AUTO_CREATE);
		Choreographer.getInstance().postFrameCallback(this::frame);
		refresh();
	}

	@Override
	protected void onStop() {
		visible = false;
		if (service != null) {
			service.setPreview(false);
			service.onChange = () -> {
			};
		}
		unbindService(connection);
		service = null;
		super.onStop();
	}

	private void frame(long time) {
		if (!visible) return;
		keys.invalidate();
		Choreographer.getInstance().postFrameCallback(this::frame);
	}

	private void toggle() {
		if (service != null && service.isRunning()) {
			startService(new Intent(this, BridgeService.class).setAction(BridgeService.STOP));
			return;
		}
		if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
			requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
		}
		ContextCompat.startForegroundService(this, new Intent(this, BridgeService.class));
	}

	private void answer(boolean allow) {
		Map.Entry<String, String> request = service == null ? null : service.request();
		if (request != null) service.answer(request.getKey(), allow);
	}

	/** While this screen is open the keys are shown live, so reading can be checked without the game. */
	private void preview() {
		if (service != null && visible) service.setPreview(true);
	}

	private void refresh() {
		boolean running = service != null && service.isRunning();
		if (running) preview();
		boolean good = running && service.hasKeyboard();
		text(R.id.title, service == null ? getString(R.string.state_stopped) : service.title());
		text(R.id.detail, service == null ? getString(R.string.hint_stopped) : service.detail());
		findViewById(R.id.dot).setBackgroundTintList(android.content.res.ColorStateList.valueOf(good ? 0xFF5BD67A : running ? 0xFFFFC82C : 0xFF77777C));
		((MaterialButton) findViewById(R.id.power)).setText(running ? R.string.stop : R.string.start);
		keys.setAlpha(good ? 1f : 0.35f);

		Map.Entry<String, String> request = running ? service.request() : null;
		findViewById(R.id.request).setVisibility(request == null ? View.GONE : View.VISIBLE);
		if (request != null) text(R.id.request_title, getString(R.string.request_title, request.getValue()));

		int[] help = {R.string.method_auto_help, R.string.method_root_help, R.string.method_usb_help};
		text(R.id.method_help, getString(help[prefs.method()]));
		int allowed = 0;
		for (boolean ok : prefs.clients().values()) if (ok) allowed++;
		text(R.id.clients, getString(R.string.clients, allowed, prefs.clients().size() - allowed));
		findViewById(R.id.forget).setEnabled(!prefs.clients().isEmpty());
		PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
		findViewById(R.id.battery).setVisibility(power.isIgnoringBatteryOptimizations(getPackageName()) ? View.GONE : View.VISIBLE);
	}

	private void text(int id, String s) {
		((TextView) findViewById(id)).setText(s);
	}

	@SuppressLint("BatteryLife")
	private void askBattery() {
		startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
	}
}
