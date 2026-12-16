package com.urlapp.controller;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 토큰 없이 동작한다. 버튼을 누르면 GitHub 웹페이지가 열리고,
 * 그 화면에서 주소와 앱 이름을 넣고 Run workflow를 누르면 APK가 만들어진다.
 */
public class MainActivity extends Activity {

    private static final String REPO_URL = "https://github.com/gimcheonbugogcho27-bot/Apk-build-program";
    private static final String BUILD_PAGE = REPO_URL + "/actions/workflows/build-apk.yml";
    private static final String LATEST_RELEASE = REPO_URL + "/releases/latest";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);

        TextView intro = new TextView(this);
        intro.setTextSize(15);
        intro.setText("1. 아래 버튼을 누르면 GitHub 빌드 화면이 열립니다.\n"
                + "2. 웹사이트 주소와 앱 이름을 입력하고 Run workflow를 누릅니다.\n"
                + "3. 약 2~3분 뒤 아래 \"최신 APK 받기\" 버튼으로 APK를 내려받습니다.");
        intro.setPadding(0, 0, 0, dp(16));
        root.addView(intro);

        Button btnBuild = new Button(this);
        btnBuild.setText("GitHub에서 APK 만들기");
        btnBuild.setOnClickListener(v -> open(BUILD_PAGE));
        root.addView(btnBuild);

        Button btnDownload = new Button(this);
        btnDownload.setText("최신 APK 받기");
        btnDownload.setOnClickListener(v -> open(LATEST_RELEASE));
        root.addView(btnDownload);
    }

    private void open(String url) {
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
