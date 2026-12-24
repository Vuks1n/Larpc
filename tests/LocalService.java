package app.larp.rpc;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import com.discord.socialsdk.rpc.*;
import java.io.*;
import org.json.*;

/** Receives frames over a real, cross-process Binder on a disposable emulator. Test APK only. */
public class LocalService extends Service {
  private void record(String msg) {
    try (FileOutputStream file = openFileOutput("trace", MODE_APPEND)) {
      file.write((msg + "\n").getBytes("UTF-8"));
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private final IDiscordRpcService.Stub service =
      new IDiscordRpcService.Stub() {
        public IDiscordRpcConnection connect(long id, String version, IDiscordRpcCallback cb)
            throws RemoteException {
          if (!"1".equals(version)) return null;
          record("CONNECT " + id);
          if (id == 12345678901234566L) return null;
          cb.onFrame("{\"cmd\":\"DISPATCH\",\"evt\":\"READY\",\"data\":{}}");
          return new IDiscordRpcConnection.Stub() {
            public void sendFrame(String frame) throws RemoteException {
              try {
                JSONObject msg = new JSONObject(frame), args = msg.getJSONObject("args");
                if (!"SET_ACTIVITY".equals(msg.getString("cmd")) || args.getInt("pid") <= 0)
                  throw new JSONException("bad request");
                record(
                    args.isNull("activity") ? "CLEAR" : args.getJSONObject("activity").toString());
                JSONObject reply =
                    new JSONObject()
                        .put("cmd", "SET_ACTIVITY")
                        .put("nonce", msg.getString("nonce"));
                if (id == 12345678901234567L
                    && !args.isNull("activity")
                    && args.getJSONObject("activity").has("assets"))
                  reply.put("evt", "ERROR").put("data", new JSONObject().put("code", 4002));
                else reply.put("evt", JSONObject.NULL).put("data", args.get("activity"));
                cb.onFrame(reply.toString());
              } catch (JSONException problem) {
                throw new AssertionError(problem);
              }
            }

            public void disconnect() {
              record("DISCONNECT");
            }
          };
        }
      };

  public IBinder onBind(Intent intent) {
    return service;
  }
}
