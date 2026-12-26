package end2120.halleffect.bridge.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import end2120.halleffect.bridge.BridgeServer;
import end2120.halleffect.bridge.KeyboardProvider;
import end2120.halleffect.bridge.RawHidProvider;
import end2120.halleffect.proto.Wire;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps the bridge running while a game is in front. */
public final class BridgeService extends Service implements BridgeServer.Host {
	static final String STOP = "stop";
	static final String ANSWER = "answer";
	private static final String TAG = "HallEffectBridge";
	private static final int RUNNING = 1;
	private static final int REQUEST = 2;

	final class Local extends Binder {
		BridgeService service() {
			return BridgeService.this;
		}
	}

	/** Android forbids touching sockets on the main thread, closing and answering included. */
	private final ExecutorService network = Executors.newSingleThreadExecutor();
	private final Handler main = new Handler(Looper.getMainLooper());
	private final Map<String, String> requests = new LinkedHashMap<>();
	private Prefs prefs;
	private NotificationManager notifications;
	private BridgeServer server;
	private UsbProvider usb;
	private volatile BridgeServer.State state = BridgeServer.State.WAITING;
	private volatile String keyboard = "";
	private volatile int clients;
	private volatile boolean rooted;
	private String problem = "";
	Runnable onChange = () -> {
	};

	@Override
	public void onCreate() {
		prefs = new Prefs(this);
		notifications = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
		notifications.createNotificationChannel(new NotificationChannel("running", getString(R.string.channel_running), NotificationManager.IMPORTANCE_LOW));
		notifications.createNotificationChannel(new NotificationChannel("request", getString(R.string.channel_request), NotificationManager.IMPORTANCE_HIGH));
	}

	@Override
	public IBinder onBind(Intent intent) {
		return new Local();
	}

	@Override
	public int onStartCommand(Intent intent, int flags, int startId) {
		String action = intent == null ? null : intent.getAction();
		if (STOP.equals(action)) {
			shutDown();
			return START_NOT_STICKY;
		}
		if (Build.VERSION.SDK_INT >= 34) startForeground(RUNNING, running(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
		else startForeground(RUNNING, running());
		if (ANSWER.equals(action)) answer(intent.getStringExtra("id"), intent.getBooleanExtra("allow", false));
		if (server == null) startServer();
		else if (action == null && usb != null) usb.askAgain();
		return START_STICKY;
	}

	private void startServer() {
		usb = new UsbProvider(this);
		RawHidProvider root = new RawHidProvider("su", "-c",
				"CLASSPATH=" + getApplicationInfo().sourceDir + " exec app_process /system/bin end2120.halleffect.bridge.RawHid");
		int method = prefs.method();
		KeyboardProvider provider = () -> {
			if (method == Prefs.USB) return withRoot(false, usb.open());
			try {
				return withRoot(true, root.open());
			} catch (IOException e) {
				Log.i(TAG, "root: " + e.getMessage());
				if (method == Prefs.ROOT || !root.unavailable) throw e;
				return withRoot(false, usb.open());
			}
		};
		try {
			server = new BridgeServer(Wire.PORT, provider, this);
			server.start();
			problem = "";
		} catch (IOException e) {
			Log.e(TAG, "cannot listen", e);
			problem = getString(R.string.port_taken);
		}
		onChange.run();
	}

	private KeyboardProvider.Link withRoot(boolean root, KeyboardProvider.Link link) {
		rooted = root;
		return link;
	}

	void restart() {
		if (server == null) return;
		stopServer();
		state = BridgeServer.State.WAITING;
		keyboard = "";
		clients = 0;
		// The port needs a moment to come free.
		main.postDelayed(this::startServer, 300);
	}

	private void shutDown() {
		stopServer();
		stopForeground(STOP_FOREGROUND_REMOVE);
		stopSelf();
		onChange.run();
	}

	@Override
	public void onDestroy() {
		stopServer();
		network.shutdown();
		notifications.cancel(REQUEST);
	}

	private void stopServer() {
		BridgeServer s = server;
		server = null;
		if (s != null) network.execute(s::stop);
	}

	// ---- from the server's threads

	@Override
	public BridgeServer.Verdict check(String clientId) {
		return prefs.verdict(clientId);
	}

	@Override
	public void ask(String clientId, String code) {
		main.post(() -> {
			requests.clear();
			requests.put(clientId, code);
			notifications.notify(REQUEST, request(clientId, code));
			onChange.run();
		});
	}

	@Override
	public void onState(BridgeServer.State now, String name, int count) {
		state = now;
		keyboard = name;
		clients = count;
		main.post(() -> {
			if (server != null) notifications.notify(RUNNING, running());
			onChange.run();
		});
	}

	// ---- for the activity

	void answer(String clientId, boolean allow) {
		if (clientId == null || !Wire.isClientId(clientId)) return;
		prefs.setVerdict(clientId, allow);
		requests.remove(clientId);
		notifications.cancel(REQUEST);
		BridgeServer s = server;
		if (s != null) network.execute(() -> s.answer(clientId, allow));
		onChange.run();
	}

	void forgetClients() {
		BridgeServer s = server;
		if (s != null) for (String id : prefs.clients().keySet()) network.execute(() -> s.revoke(id));
		prefs.forgetClients();
		onChange.run();
	}

	boolean isRunning() {
		return server != null;
	}

	/** Client id to code, or null. */
	Map.Entry<String, String> request() {
		return requests.isEmpty() ? null : requests.entrySet().iterator().next();
	}

	void setPreview(boolean on) {
		if (server != null) server.setPreview(on);
	}

	float depth(int usage) {
		if (server == null) return 0f;
		int[] t = server.travelOf(usage);
		return Math.min(1f, t[0] / (float) t[1]);
	}

	int travel(int usage) {
		return server == null ? 0 : server.travelOf(usage)[0];
	}

	boolean hasKeyboard() {
		return state == BridgeServer.State.READY || state == BridgeServer.State.PLAYING;
	}

	int clients() {
		return clients;
	}

	String title() {
		if (server == null) return problem.isEmpty() ? getString(R.string.state_stopped) : problem;
		switch (state) {
			case NO_KEYBOARD:
				return getString(R.string.state_no_keyboard);
			case NO_ACCESS:
				return getString(R.string.state_no_access);
			case READY:
			case PLAYING:
				return keyboard;
			default:
				return getString(R.string.state_waiting);
		}
	}

	String detail() {
		if (server == null) return getString(R.string.hint_stopped);
		switch (state) {
			case NO_KEYBOARD:
				return getString(R.string.hint_no_keyboard);
			case NO_ACCESS:
				return getString(prefs.method() == Prefs.ROOT ? R.string.hint_root : R.string.hint_no_access);
			case READY:
			case PLAYING:
				return getString(rooted ? R.string.via_root : R.string.via_usb) + " / " + getString(clients > 0 ? R.string.game_connected : R.string.game_missing);
			default:
				return getString(R.string.hint_waiting);
		}
	}

	private Notification running() {
		return new NotificationCompat.Builder(this, "running")
				.setSmallIcon(R.drawable.ic_magnet)
				.setContentTitle(title())
				.setContentText(detail())
				.setOngoing(true)
				.setSilent(true)
				.setContentIntent(open())
				.addAction(0, getString(R.string.stop), PendingIntent.getService(this, 1, new Intent(this, BridgeService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE))
				.build();
	}

	private Notification request(String id, String code) {
		return new NotificationCompat.Builder(this, "request")
				.setSmallIcon(R.drawable.ic_magnet)
				.setContentTitle(getString(R.string.request_title, code))
				.setContentText(getString(R.string.request_text))
				.setPriority(NotificationCompat.PRIORITY_HIGH)
				.setCategory(NotificationCompat.CATEGORY_CALL)
				.setContentIntent(open())
				.addAction(0, getString(R.string.allow), answerIntent(2, id, true))
				.addAction(0, getString(R.string.deny), answerIntent(3, id, false))
				.build();
	}

	private PendingIntent answerIntent(int code, String id, boolean allow) {
		Intent intent = new Intent(this, BridgeService.class).setAction(ANSWER).putExtra("id", id).putExtra("allow", allow);
		return PendingIntent.getService(this, code, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
	}

	private PendingIntent open() {
		return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
	}
}
