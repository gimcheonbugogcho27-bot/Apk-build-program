package com.urlapp.controller;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 주소와 앱 이름을 받아 GitHub Actions 자동 빌드(build-apk.yml)를 실행하고,
 * 완료되면 APK 다운로드 링크를 보여 줍니다.
 */
public class MainActivity extends Activity {

    private static final String OWNER = "gimcheonbugogcho27-bot";
    private static final String REPO = "Apk-build-program";
    private static final String WORKFLOW_FILE = "build-apk.yml";

    private SharedPreferences prefs;
    private EditText etUrl;
    private EditText etName;
    private EditText etToken;
    private TextView tvStatus;
    private Button btnBuild;
    private Button btnDownload;
    private String downloadUrl = null;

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

        root.addView(label("웹사이트 주소"));
        etUrl = input("https://...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(etUrl);

        root.addView(label("앱 이름"));
        etName = input("예: 우리반 게시판", InputType.TYPE_CLASS_TEXT);
        root.addView(etName);

        boolean hasToken = !prefs.getString("token", "").isEmpty();
        root.addView(label("GitHub 토큰 (한 번 입력하면 이 폰에 저장됩니다)"));
        etToken = input(hasToken ? "저장된 토큰 사용 중 (바꾸려면 새로 입력)" : "github_pat_ 로 시작하는 토큰",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(etToken);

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
        tvStatus.setPadding(0, dp(16), 0, 0);
        tvStatus.setTextSize(15);
        tvStatus.setText("주소와 앱 이름을 넣고 APK 만들기를 누르세요.");
        root.addView(tvStatus);
    }

    private void onBuild() {
        final String url = etUrl.getText().toString().trim();
        final String name = etName.getText().toString().trim();
        String typedToken = etToken.getText().toString().trim();

        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            toast("주소는 https:// 로 시작해야 합니다.");
            return;
        }
        if (name.isEmpty()) {
            toast("앱 이름을 입력하세요.");
            return;
        }
        if (!typedToken.isEmpty()) {
            prefs.edit().putString("token", typedToken).apply();
        }
        final String token = prefs.getString("token", "");
        if (token.isEmpty()) {
            toast("GitHub 토큰을 입력하세요.");
            return;
        }

        btnBuild.setEnabled(false);
        btnDownload.setVisibility(View.GONE);
        downloadUrl = null;
        setStatus("빌드 요청을 보내는 중...");

        new Thread(() -> {
            try {
                long startedAt = System.currentTimeMillis();
                JSONObject inputs = new JSONObject().put("url", url).put("app_name", name);
                JSONObject body = new JSONObject().put("ref", "main").put("inputs", inputs);

                Resp r = http("POST", api("actions/workflows/" + WORKFLOW_FILE + "/dispatches"),
                        token, body.toString());
                if (r.code != 204) {
                    fail("빌드 요청 실패 (" + r.code + ")\n" + r.body);
                    return;
                }
                setStatus("빌드를 시작했습니다. 끝날 때까지 기다리는 중...");

                for (int i = 0; i < 60; i++) {
                    Thread.sleep(15000);
                    JSONObject run = findRun(token, startedAt);
                    if (run == null) {
                        setStatus("실행 기록을 찾는 중...");
                        continue;
                    }
                    String status = run.optString("status");
                    String conclusion = run.optString("conclusion");
                    String runUrl = run.optString("html_url");
                    if (!"completed".equals(status)) {
                        setStatus("진행 중: " + status + "\n" + runUrl);
                        continue;
                    }
                    if (!"success".equals(conclusion)) {
                        fail("빌드 실패 (" + conclusion + ")\n" + runUrl);
                        return;
                    }
                    String link = findDownload(token);
                    if (link == null || link.isEmpty()) {
                        fail("빌드는 성공했지만 APK 파일을 찾지 못했습니다.\n" + runUrl);
                        return;
                    }
                    done(link);
                    return;
                }
                fail("15분 안에 끝나지 않았습니다. GitHub의 Actions 탭에서 확인하세요.");
            } catch (Exception e) {
                fail("오류: " + e.getMessage());
            }
        }).start();
    }

    /** 이번 요청 이후에 만들어진 가장 최근 실행을 찾는다. */
    private JSONObject findRun(String token, long startedAt) throws Exception {
        Resp r = http("GET", api("actions/workflows/" + WORKFLOW_FILE + "/runs?per_page=5"), token, null);
        if (r.code != 200) {
            return null;
        }
        JSONArray runs = new JSONObject(r.body).optJSONArray("workflow_runs");
        if (runs == null) {
            return null;
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.getJSONObject(i);
            long created = format.parse(run.optString("created_at")).getTime();
            if (created >= startedAt - 60000) {
                return run;
            }
        }
        return null;
    }

    /** 최신 릴리스의 첫 번째 파일(APK) 다운로드 주소를 가져온다. */
    private String findDownload(String token) throws Exception {
        Resp r = http("GET", api("releases/latest"), token, null);
        if (r.code != 200) {
            return null;
        }
        JSONArray assets = new JSONObject(r.body).optJSONArray("assets");
        if (assets == null || assets.length() == 0) {
            return null;
        }
        return assets.getJSONObject(0).optString("browser_download_url");
    }

    private static String api(String path) {
        return "https://api.github.com/repos/" + OWNER + "/" + REPO + "/" + path;
    }

    private Resp http(String method, String urlStr, String token, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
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
            tvStatus.setText("완료! 아래 APK 다운로드 버튼을 누르세요.\n" + link);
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
