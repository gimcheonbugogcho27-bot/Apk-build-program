package com.urlapp.controller;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 앱 안에서 주소, 앱 이름, 아이콘을 넣으면 중계 서버(Render)가 GitHub 빌드를 시작한다.
 * GitHub 토큰은 서버에만 있고, 이 앱에는 들어 있지 않다.
 * 앱 암호와 마지막 입력값은 폰에 저장한다.
 */
public class MainActivity extends Activity {

    private static final String RELAY = "https://apk-maker-relay.onrender.com";
    private static final int REQ_PICK_ICON = 1;

    // 색 (밝은 테마)
    private static final int COLOR_BG = Color.parseColor("#F3F5FA");
    private static final int COLOR_CARD = Color.WHITE;
    private static final int COLOR_PRIMARY = Color.parseColor("#3B6EF5");
    private static final int COLOR_PRIMARY_DARK = Color.parseColor("#2A56C9");
    private static final int COLOR_TEXT = Color.parseColor("#1F2937");
    private static final int COLOR_MUTED = Color.parseColor("#6B7280");
    private static final int COLOR_OK = Color.parseColor("#16A34A");
    private static final int COLOR_ERR = Color.parseColor("#DC2626");
    private static final int COLOR_INPUT_BG = Color.parseColor("#F9FAFB");
    private static final int COLOR_LINE = Color.parseColor("#E5E7EB");

    private SharedPreferences prefs;
    private EditText etPassword;
    private EditText etUrl;
    private EditText etName;
    private TextView tvIcon;
    private ImageView ivIcon;
    private TextView tvStatus;
    private ProgressBar progress;
    private Button btnBuild;
    private Button btnDownloadApk;
    private Button btnDownloadExe;
    private String apkUrl = null;
    private String exeUrl = null;
    private String iconB64 = "";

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

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COLOR_BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(24));
        scroll.addView(root);
        setContentView(scroll);

        // 제목
        TextView title = new TextView(this);
        title.setText("APK 만들기");
        title.setTextSize(26);
        title.setTextColor(COLOR_TEXT);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("주소를 넣으면 앱(APK)을 만들어 드려요");
        subtitle.setTextSize(14);
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setPadding(0, dp(2), 0, dp(4));
        root.addView(subtitle);

        // 카드 1: 앱 암호
        LinearLayout cardAuth = card(root);
        boolean hasPassword = !prefs.getString("password", "").isEmpty();
        cardAuth.addView(sectionTitle("1. 앱 암호"));
        cardAuth.addView(hint(hasPassword
                ? "저장되어 있습니다. 바꾸려면 새로 입력하세요."
                : "서버에 설정한 암호를 처음 한 번 입력하세요."));
        etPassword = input("암호 입력", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        cardAuth.addView(etPassword);

        // 카드 2: 앱 정보
        LinearLayout cardInfo = card(root);
        cardInfo.addView(sectionTitle("2. 앱 정보"));
        cardInfo.addView(label("웹사이트 주소"));
        etUrl = input("https://...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        etUrl.setText(prefs.getString("last_url", ""));
        cardInfo.addView(etUrl);
        cardInfo.addView(label("앱 이름"));
        etName = input("예: 우리반 게시판", InputType.TYPE_CLASS_TEXT);
        etName.setText(prefs.getString("last_name", ""));
        cardInfo.addView(etName);

        // 카드 3: 아이콘
        LinearLayout cardIcon = card(root);
        cardIcon.addView(sectionTitle("3. 앱 아이콘 (선택)"));
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setGravity(Gravity.CENTER_VERTICAL);
        ivIcon = new ImageView(this);
        ivIcon.setBackground(roundRect(COLOR_INPUT_BG, COLOR_LINE, 12));
        ivIcon.setImageResource(android.R.drawable.ic_menu_gallery);
        ivIcon.setPadding(dp(12), dp(12), dp(12), dp(12));
        iconRow.addView(ivIcon, new LinearLayout.LayoutParams(dp(72), dp(72)));

        LinearLayout iconText = new LinearLayout(this);
        iconText.setOrientation(LinearLayout.VERTICAL);
        iconText.setPadding(dp(12), 0, 0, 0);
        tvIcon = new TextView(this);
        tvIcon.setText("선택하지 않으면 기본 아이콘을 씁니다.");
        tvIcon.setTextSize(13);
        tvIcon.setTextColor(COLOR_MUTED);
        iconText.addView(tvIcon);
        Button btnIcon = outlineButton("사진에서 고르기");
        btnIcon.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            startActivityForResult(pick, REQ_PICK_ICON);
        });
        iconText.addView(btnIcon);
        iconRow.addView(iconText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cardIcon.addView(iconRow);

        // 빌드 버튼
        btnBuild = primaryButton("APK 만들기");
        btnBuild.setOnClickListener(v -> onBuild());
        LinearLayout.LayoutParams btnLp = matchWrap();
        btnLp.topMargin = dp(12);
        root.addView(btnBuild, btnLp);

        // 상태 카드
        LinearLayout cardStatus = card(root);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        cardStatus.addView(progress, matchWrap());

        tvStatus = new TextView(this);
        tvStatus.setTextSize(15);
        tvStatus.setTextColor(COLOR_TEXT);
        tvStatus.setText("준비됐어요. 입력 후 APK 만들기를 누르세요.");
        cardStatus.addView(tvStatus);

        btnDownloadApk = primaryButton("APK 다운로드 (안드로이드)");
        btnDownloadApk.setBackground(roundRect(COLOR_OK, COLOR_OK, 12));
        btnDownloadApk.setVisibility(View.GONE);
        btnDownloadApk.setOnClickListener(v -> {
            if (apkUrl != null) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)));
            }
        });
        LinearLayout.LayoutParams dlLp = matchWrap();
        dlLp.topMargin = dp(12);
        cardStatus.addView(btnDownloadApk, dlLp);

        btnDownloadExe = primaryButton("EXE 다운로드 (컴퓨터)");
        btnDownloadExe.setBackground(roundRect(COLOR_PRIMARY_DARK, COLOR_PRIMARY_DARK, 12));
        btnDownloadExe.setVisibility(View.GONE);
        btnDownloadExe.setOnClickListener(v -> {
            if (exeUrl != null) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(exeUrl)));
            }
        });
        LinearLayout.LayoutParams exeLp = matchWrap();
        exeLp.topMargin = dp(8);
        cardStatus.addView(btnDownloadExe, exeLp);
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
        prefs.edit().putString("last_url", url).putString("last_name", name).apply();

        btnBuild.setEnabled(false);
        btnDownloadApk.setVisibility(View.GONE);
        btnDownloadExe.setVisibility(View.GONE);
        apkUrl = null;
        exeUrl = null;
        setBusy(true);
        setStatus("빌드 요청을 보내는 중...", COLOR_TEXT);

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
                setStatus("빌드를 시작했습니다. 보통 2~3분 걸려요.", COLOR_TEXT);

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
                        setStatus("만드는 중입니다... (" + j.optString("status", "대기") + ")", COLOR_TEXT);
                        continue;
                    }
                    if ("done".equals(state)) {
                        done(j.optString("apk"), j.optString("exe"));
                        return;
                    }
                    fail("빌드에 실패했어요. (" + j.optString("conclusion") + ")\n" + j.optString("run_url"));
                    return;
                }
                fail("15분 안에 끝나지 않았어요. 나중에 다시 확인해 주세요.");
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
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 85, bo);
            iconB64 = Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
            ivIcon.setImageBitmap(small);
            ivIcon.setPadding(0, 0, 0, 0);
            tvIcon.setText("아이콘을 골랐어요.");
            tvIcon.setTextColor(COLOR_OK);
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

    private void done(String apk, String exe) {
        runOnUiThread(() -> {
            apkUrl = apk.isEmpty() ? null : apk;
            exeUrl = exe.isEmpty() ? null : exe;
            setBusy(false);
            tvStatus.setTextColor(COLOR_OK);
            tvStatus.setText("완료! 필요한 파일을 받으세요.\n"
                    + "APK: 안드로이드 폰용 / EXE: Windows 컴퓨터용");
            btnDownloadApk.setVisibility(apkUrl != null ? View.VISIBLE : View.GONE);
            btnDownloadExe.setVisibility(exeUrl != null ? View.VISIBLE : View.GONE);
            btnBuild.setEnabled(true);
        });
    }

    private void fail(String message) {
        runOnUiThread(() -> {
            setBusy(false);
            tvStatus.setTextColor(COLOR_ERR);
            tvStatus.setText(message);
            btnBuild.setEnabled(true);
        });
    }

    private void setStatus(String message) {
        setStatus(message, COLOR_TEXT);
    }

    private void setStatus(String message, int color) {
        runOnUiThread(() -> {
            tvStatus.setTextColor(color);
            tvStatus.setText(message);
        });
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
    }

    // ---- 화면 부품 ----

    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(roundRect(COLOR_CARD, COLOR_LINE, 16));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = dp(12);
        parent.addView(card, lp);
        return card;
    }

    private TextView sectionTitle(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(17);
        t.setTextColor(COLOR_TEXT);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, 0, 0, dp(6));
        return t;
    }

    private TextView hint(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(COLOR_MUTED);
        t.setPadding(0, 0, 0, dp(6));
        return t;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(COLOR_MUTED);
        t.setPadding(0, dp(10), 0, dp(4));
        return t;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(COLOR_TEXT);
        e.setHintTextColor(Color.parseColor("#9CA3AF"));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(roundRect(COLOR_INPUT_BG, COLOR_LINE, 10));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(4);
        e.setLayoutParams(lp);
        return e;
    }

    private Button primaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTextColor(Color.WHITE);
        b.setTypeface(null, Typeface.BOLD);
        b.setBackground(roundRect(COLOR_PRIMARY, COLOR_PRIMARY_DARK, 12));
        b.setMinHeight(dp(52));
        return b;
    }

    private Button outlineButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(COLOR_PRIMARY);
        b.setBackground(roundRect(COLOR_CARD, COLOR_PRIMARY, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
        lp.topMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
