package end2120.halleffect.bridge.app;

import android.content.Context;
import android.content.SharedPreferences;

import end2120.halleffect.bridge.BridgeServer;

import java.util.HashMap;
import java.util.Map;

/** Reading method, and who may connect. */
final class Prefs {
	static final int AUTO = 0;
	static final int ROOT = 1;
	static final int USB = 2;

	private final SharedPreferences store;

	Prefs(Context context) {
		store = context.getSharedPreferences("bridge", Context.MODE_PRIVATE);
	}

	int method() {
		return store.getInt("method", AUTO);
	}

	void setMethod(int method) {
		store.edit().putInt("method", method).apply();
	}

	BridgeServer.Verdict verdict(String clientId) {
		if (!store.contains("client." + clientId)) return BridgeServer.Verdict.ASK;
		return store.getBoolean("client." + clientId, false) ? BridgeServer.Verdict.ALLOW : BridgeServer.Verdict.DENY;
	}

	void setVerdict(String clientId, boolean allow) {
		store.edit().putBoolean("client." + clientId, allow).apply();
	}

	Map<String, Boolean> clients() {
		Map<String, Boolean> out = new HashMap<>();
		for (Map.Entry<String, ?> e : store.getAll().entrySet()) {
			if (e.getKey().startsWith("client.")) out.put(e.getKey().substring(7), (Boolean) e.getValue());
		}
		return out;
	}

	void forgetClients() {
		SharedPreferences.Editor edit = store.edit();
		for (String id : clients().keySet()) edit.remove("client." + id);
		edit.apply();
	}
}
