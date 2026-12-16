package com.urlapp.controller;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Base64;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 앱 안에서 주소와 앱 이름을 넣으면, 중계 서버(Render)가 GitHub 빌드를 시작한다.
 * GitHub 토큰은 서버에만 있고, 이 앱에는 들어 있지 않다.
 * 앱 암호는 처음 한 번 입력해서 폰에 저장한다.
 */
public class MainActivity extends Activity {

    private static final String RELAY = "https://apk-maker-relay.onrender.com";

    private SharedPreferences prefs;
    private EditText etPassword;
    private EditText etUrl;
    private EditText etName;
    private TextView tvStatus;
    private Button btnBuild;
    private Button btnDownload;
    private String downloadUrl = null;
    private String iconB64 = "";
    private TextView tvIcon;
    private static final int REQ_PICK_ICON = 1;

    private static class Resp {
        final int code;
        final String body;

        Resp(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("apk_maker", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);

        boolean hasPassword = !prefs.getString("password", "").isEmpty();
        root.addView(label("앱 암호" + (hasPassword ? " (저장됨, 바꾸려면 새로 입력)" : " (처음 한 번 입력)")));
        etPassword = input(hasPassword ? "저장된 암호 사용 중" : "서버에 설정한 암호",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(etPassword);

        root.addView(label("웹사이트 주소"));
        etUrl = input("https://...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(etUrl);

        root.addView(label("앱 이름"));
        etName = input("예: 우리반 게시판", InputType.TYPE_CLASS_TEXT);
        root.addView(etName);

        root.addView(label("앱 아이콘 (선택)"));
        Button btnIcon = new Button(this);
        btnIcon.setText("사진에서 아이콘 고르기");
        btnIcon.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            startActivityForResult(pick, REQ_PICK_ICON);
        });
        root.addView(btnIcon);
        tvIcon = new TextView(this);
        tvIcon.setText("아이콘: 없음 (기본 아이콘 사용)");
        root.addView(tvIcon);

        btnBuild = new Button(this);
        btnBuild.setText("APK 만들기");
        btnBuild.setOnClickListener(v -> onBuild());
        root.addView(btnBuild);

        btnDownload = new Button(this);
        btnDownload.setText("APK 다운로드");
        btnDownload.setVisibility(View.GONE);
        btnDownload.setOnClickListener(v -> {
            if (downloadUrl != null) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)));
            }
        });
        root.addView(btnDownload);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(15);
        tvStatus.setPadding(0, dp(16), 0, 0);
        tvStatus.setText("주소와 앱 이름을 넣고 APK 만들기를 누르세요.");
        root.addView(tvStatus);
    }

    private void onBuild() {
        String typedPassword = etPassword.getText().toString().trim();
        final String url = etUrl.getText().toString().trim();
        final String name = etName.getText().toString().trim();

        if (!typedPassword.isEmpty()) {
            prefs.edit().putString("password", typedPassword).apply();
        }
        final String password = prefs.getString("password", "");
        if (password.isEmpty()) {
            toast("앱 암호를 입력하세요.");
            return;
        }
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            toast("주소는 https:// 로 시작해야 합니다.");
            return;
        }
        if (name.isEmpty()) {
            toast("앱 이름을 입력하세요.");
            return;
        }

        btnBuild.setEnabled(false);
        btnDownload.setVisibility(View.GONE);
        downloadUrl = null;
        setStatus("빌드 요청을 보내는 중...");

        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("url", url)
                        .put("app_name", name)
                        .put("icon_b64", iconB64);
                Resp r = http("POST", RELAY + "/api/build", password, body.toString());
                if (r.code != 202) {
                    fail(errorText(r));
                    return;
                }
                setStatus("빌드를 시작했습니다. 완료될 때까지 기다리는 중...");

                for (int i = 0; i < 60; i++) {
                    Thread.sleep(15000);
                    Resp s = http("GET", RELAY + "/api/status", password, null);
                    if (s.code != 200) {
                        fail(errorText(s));
                        return;
                    }
                    JSONObject j = new JSONObject(s.body);
                    String state = j.optString("state");
                    if ("running".equals(state) || "none".equals(state)) {
                        setStatus("진행 중입니다. (" + j.optString("status", "대기") + ")");
                        continue;
                    }
                    if ("done".equals(state)) {
                        done(j.optString("download"));
                        return;
                    }
                    fail("빌드 실패 (" + j.optString("conclusion") + ")\n" + j.optString("run_url"));
                    return;
                }
                fail("15분 안에 끝나지 않았습니다. 나중에 다시 확인해 주세요.");
            } catch (Exception e) {
                fail("오류: " + e.getMessage());
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_ICON || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            Bitmap src = BitmapFactory.decodeStream(in);
            if (src == null) {
                toast("이미지를 읽을 수 없습니다.");
                return;
            }
            int side = Math.min(src.getWidth(), src.getHeight());
            Bitmap square = Bitmap.createBitmap(src,
                    (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
            Bitmap small = Bitmap.createScaledBitmap(square, 128, 128, true);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 85, bo);
            iconB64 = Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
            tvIcon.setText("아이콘: 선택됨");
        } catch (Exception e) {
            toast("아이콘 불러오기 실패: " + e.getMessage());
        }
    }

    private String errorText(Resp r) {
        try {
            String msg = new JSONObject(r.body).optString("error");
            if (!msg.isEmpty()) {
                return msg;
            }
        } catch (Exception ignored) {
        }
        return "서버 응답 오류 (" + r.code + ")";
    }

    private Resp http(String method, String urlStr, String password, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("X-App-Password", password);
        c.setRequestProperty("Accept", "application/json");
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = c.getResponseCode();
        InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = "";
        if (is != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                bo.write(buf, 0, n);
            }
            is.close();
            text = new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
        c.disconnect();
        return new Resp(code, text);
    }

    private void done(String link) {
        runOnUiThread(() -> {
            downloadUrl = link;
            tvStatus.setText("완료! APK 다운로드 버튼을 누르세요.");
            btnDownload.setVisibility(View.VISIBLE);
            btnBuild.setEnabled(true);
        });
    }

    private void fail(String message) {
        runOnUiThread(() -> {
            tvStatus.setText(message);
            btnBuild.setEnabled(true);
        });
    }

    private void setStatus(String message) {
        runOnUiThread(() -> tvStatus.setText(message));
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        return e;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
