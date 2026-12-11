package kr.fun.taximeter;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.location.*;
import android.media.*;
import android.os.*;
import android.view.*;
import java.util.Calendar;

public class MainActivity extends Activity implements LocationListener {
  static final int EMPTY = 0, DRIVE = 1, PAY = 2;
  int state = EMPTY, fare, anim;
  boolean outCity, sim, sound = true, deluxe;
  int nightMode = -1; // -1 자동, 0, 20, 40
  double meters, remain = 1600, acc, speed;
  long driveMs, last, fixAt;
  Location prev;
  LocationManager lm;
  ToneGenerator tone;
  Meter view;
  final Handler h = new Handler();

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    view = new Meter(this);
    setContentView(view);
    tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 70);
    lm = (LocationManager) getSystemService(LOCATION_SERVICE);
    try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this); } catch (Exception e) {}
    last = SystemClock.elapsedRealtime();
    h.post(loop);
  }
  @Override public void onDestroy() {
    h.removeCallbacks(loop);
    try { lm.removeUpdates(this); } catch (Exception e) {}
    tone.release();
    super.onDestroy();
  }

  public void onLocationChanged(Location l) {
    double v = l.getSpeed();
    if (!l.hasSpeed() && prev != null && l.getTime() > prev.getTime())
      v = l.distanceTo(prev) * 1000.0 / (l.getTime() - prev.getTime());
    speed = v < 1 ? 0 : v;
    prev = l;
    fixAt = SystemClock.elapsedRealtime();
  }
  public void onStatusChanged(String p, int s, Bundle b) {}
  public void onProviderEnabled(String p) {}
  public void onProviderDisabled(String p) {}

  boolean gps() { return fixAt > 0 && SystemClock.elapsedRealtime() - fixAt < 3000; }
  double velocity() { return sim ? 13.9 : gps() ? speed : 0; }

  // 서울 기준 심야할증
  int night() {
    if (nightMode >= 0) return nightMode;
    int t = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
    if (deluxe) return t >= 22 || t < 4 ? 20 : 0;
    if (t >= 23 || t < 2) return 40;
    return t == 22 || (t >= 2 && t < 4) ? 20 : 0;
  }
  int rate() { return night() + (outCity ? 20 : 0); }
  int baseFare() { return (int) Math.round((deluxe ? 7000 : 4800) * (100 + rate()) / 10000.0) * 100; }

  final Runnable loop = new Runnable() {
    public void run() {
      long now = SystemClock.elapsedRealtime();
      double dt = (now - last) / 1000.0;
      last = now;
      if (state == DRIVE) {
        double v = velocity(), unit = deluxe ? 151 : 131, sec = deluxe ? 36 : 30;
        // 저속이면 시간, 아니면 거리로 환산 (중형 15.72km/h 경계)
        double eq = Math.max(v, unit / sec) * dt;
        driveMs += (long) (dt * 1000);
        meters += v * dt;
        if (remain > 0) { remain -= eq; if (remain < 0) { acc -= remain; remain = 0; } }
        else acc += eq;
        while (acc >= unit) {
          acc -= unit;
          fare += (deluxe ? 2 : 1) * (100 + rate());
          if (sound) tone.startTone(ToneGenerator.TONE_PROP_BEEP, 80);
        }
        if (v > 0) anim++;
      }
      view.invalidate();
      h.postDelayed(this, 100);
    }
  };

  void reset() { state = EMPTY; fare = 0; meters = 0; acc = 0; driveMs = 0; remain = deluxe ? 3000 : 1600; }

  void press(int i) {
    if (i == 0) { if (state == EMPTY) { reset(); fare = baseFare(); } state = DRIVE; }
    else if (i == 1) { if (state == DRIVE) state = PAY; }
    else if (i == 2) reset();
    else if (i == 3) nightMode = nightMode == -1 ? 0 : nightMode == 0 ? 20 : nightMode == 20 ? 40 : -1;
    else if (i == 4) outCity = !outCity;
    else if (i == 5) { if (state == EMPTY) { deluxe = !deluxe; reset(); } }
    else if (i == 6) sim = !sim;
    else if (i == 7) sound = !sound;
    else finish();
  }

  class Meter extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    float scale = 1, dx, dy;
    final float[] bx = {20, 250, 480, 710, 940, 1140, 1330, 1520, 1710};
    final float[] bw = {215, 215, 215, 215, 185, 175, 175, 175, 190};
    Meter(Context c) { super(c); }

    void box(Canvas c, float x, float y, float w, float h, int fill, int line) {
      RectF r = new RectF(x, y, x + w, y + h);
      p.setStyle(Paint.Style.FILL); p.setColor(fill); c.drawRoundRect(r, 12, 12, p);
      p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(line); c.drawRoundRect(r, 12, 12, p);
      p.setStyle(Paint.Style.FILL);
    }
    void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align a) {
      p.setColor(color); p.setTextSize(size); p.setTextAlign(a);
      p.setTypeface(Typeface.DEFAULT_BOLD); c.drawText(s, x, y, p);
    }
    // 끝을 비스듬히 깎은 LED 세그먼트 숫자, 오른쪽 정렬
    void digits(Canvas c, String s, float right, float y, float w, float h) {
      int[] seg = {63, 6, 91, 79, 102, 109, 125, 7, 127, 111};
      float t = w * .16f, g = w * .045f, m = h / 2, u = t / 2, x = right;
      float[][] q = {
        {g,0, w-g,0, w-g-t,t, g+t,t},
        {w,g, w,m-g, w-t,m-g-u, w-t,g+t},
        {w,m+g, w,h-g, w-t,h-g-t, w-t,m+g+u},
        {g,h, w-g,h, w-g-t,h-t, g+t,h-t},
        {0,m+g, 0,h-g, t,h-g-t, t,m+g+u},
        {0,g, 0,m-g, t,m-g-u, t,g+t},
        {g+u/2,m, g+t,m-u, w-g-t,m-u, w-g-u/2,m, w-g-t,m+u, g+t,m+u}};
      Path path = new Path();
      for (int i = s.length() - 1; i >= 0; i--) {
        char ch = s.charAt(i);
        if (ch == ':' || ch == '.') {
          x -= t * 3;
          path.addCircle(x + t, y + h - u, u, Path.Direction.CW);
          if (ch == ':') path.addCircle(x + t, y + h * .3f, u, Path.Direction.CW);
          continue;
        }
        x -= w;
        for (int k = 0; k < 7; k++) {
          if ((seg[ch - '0'] >> k & 1) == 0) continue;
          path.moveTo(x + q[k][0], y + q[k][1]);
          for (int j = 2; j < q[k].length; j += 2) path.lineTo(x + q[k][j], y + q[k][j + 1]);
          path.close();
        }
        x -= w * .28f;
      }
      p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(t * .45f); p.setColor(0x44ff1a1a); c.drawPath(path, p);
      p.setStyle(Paint.Style.FILL); p.setColor(0xffff2a1f); c.drawPath(path, p);
    }

    // 말 외곽선 좌표 (x,y 쌍): 머리·등·꼬리 + 다리 자세 3개
    final int[] top = {60,70, 45,60, 22,72, 10,66, 14,55, 50,16, 100,70, 140,58, 176,68, 200,60, 215,72, 235,75, 256,58, 255,72, 238,90, 215,90, 185,80};
    final int[][] legs = {
      {60,70, 62,84, 50,95, 52,115, 56,145, 55,175, 68,177, 68,140, 72,150, 80,170, 90,168, 80,140, 82,122, 100,108, 135,104, 170,112, 228,143, 236,148, 243,130, 228,122, 190,100, 185,80},
      {60,70, 62,85, 45,95, 30,112, 32,135, 45,158, 55,158, 47,135, 50,118, 70,108, 100,102, 140,100, 165,115, 168,135, 155,165, 158,178, 168,176, 180,140, 188,115, 185,80},
      {60,70, 58,88, 48,105, 30,130, 8,157, 12,168, 24,166, 50,140, 80,115, 110,102, 140,100, 170,115, 188,135, 195,175, 207,176, 212,140, 205,115, 188,95, 185,80}};
    float[][] frames;
    float[] grid;

    // 선을 8px 도트 격자에 찍는다
    void line(java.util.HashSet<Integer> set, int[] a) {
      for (int i = 0; i + 3 < a.length; i += 2) {
        float x0 = (80 + a[i] * 1.55f) / 8, y0 = (165 + a[i+1] * 1.55f) / 8;
        float x1 = (80 + a[i+2] * 1.55f) / 8, y1 = (165 + a[i+3] * 1.55f) / 8;
        int n = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int k = 0; k <= n; k++) {
          float f = n == 0 ? 0 : (float) k / n;
          set.add(Math.round(y0 + (y1 - y0) * f) * 1000 + Math.round(x0 + (x1 - x0) * f));
        }
      }
    }
    void buildHorse() {
      frames = new float[3][];
      for (int f = 0; f < 3; f++) {
        java.util.HashSet<Integer> set = new java.util.HashSet<Integer>();
        line(set, top); line(set, legs[f]);
        // 갈기는 두껍게
        for (int d = 0; d <= 8; d += 4) line(set, new int[]{50 + d,18, 98 + d,68});
        frames[f] = new float[set.size() * 2];
        int i = 0;
        for (int v : set) { frames[f][i++] = (v % 1000) * 8; frames[f][i++] = (v / 1000) * 8; }
      }
      grid = new float[63 * 34 * 2];
      int i = 0;
      for (int x = 0; x < 63; x++) for (int y = 0; y < 34; y++) { grid[i++] = 40 + x * 8; grid[i++] = 176 + y * 8; }
    }
    void horse(Canvas c) {
      if (frames == null) buildHorse();
      p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeWidth(3); p.setColor(0xff1c2433); c.drawPoints(grid, p);
      p.setStrokeWidth(7.5f); p.setColor(0xff2ee6b0); c.drawPoints(frames[anim / 2 % 3], p);
      p.setStrokeCap(Paint.Cap.BUTT); p.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas c) {
      scale = Math.min(getWidth() / 1920f, getHeight() / 720f);
      dx = (getWidth() - 1920 * scale) / 2; dy = (getHeight() - 720 * scale) / 2;
      c.drawColor(0xff05070d);
      c.translate(dx, dy); c.scale(scale, scale);
      Paint.Align L = Paint.Align.LEFT, C = Paint.Align.CENTER, R = Paint.Align.RIGHT;
      int panel = 0xff0b101c, edge = 0xff2c3a55, white = 0xffffffff;

      String[] tabs = {"빈 차", "주 행", "지 불"};
      int[] tc = {0xff1f8f55, 0xffe0242c, 0xffa37a1c};
      for (int i = 0; i < 3; i++) {
        box(c, 20 + i * 190, 20, 170, 80, state == i ? tc[i] : panel, tc[i]);
        text(c, tabs[i], 105 + i * 190, 73, 38, white, C);
      }
      if (night() > 0) { box(c, 760, 25, 220, 70, 0xff6b2a22, 0xffd0604a); text(c, "심야 " + night() + "%", 870, 72, 34, white, C); }
      if (outCity) { box(c, 1000, 25, 220, 70, 0xff6b2a22, 0xffd0604a); text(c, "시외 +20%", 1110, 72, 34, white, C); }
      box(c, 1480, 25, 270, 70, panel, 0xff27c08a);
      text(c, sim ? "모의주행" : gps() ? "GPS 수신" : "GPS 없음", 1615, 72, 34, 0xff52f0b4, C);
      Calendar n = Calendar.getInstance();
      box(c, 1770, 25, 130, 70, panel, edge);
      text(c, String.format("%02d:%02d", n.get(11), n.get(12)), 1835, 72, 36, white, C);

      box(c, 20, 120, 540, 330, panel, edge);
      text(c, "운행 표시", 40, 160, 28, white, L);
      if (state == DRIVE && velocity() < 15.72 / 3.6) text(c, "시간요금", 540, 160, 28, 0xffffc93c, R);
      horse(c);

      box(c, 580, 120, 1320, 330, panel, 0xff7a2630);
      text(c, "요금 · 기본 " + String.format("%,d", baseFare()) + "원", 600, 160, 28, white, L);
      digits(c, "" + fare, 1740, 195, 150, 230);
      text(c, "원", 1820, 425, 110, 0xffff2a1f, C);

      String[] labels = {"주행거리 (km)", "현재속도 (km/h)", "주행시간", "기본거리 잔여"};
      for (int i = 0; i < 4; i++) {
        box(c, 20 + i * 473, 470, 458, 130, panel, edge);
        text(c, labels[i], 38 + i * 473, 500, 24, white, L);
      }
      digits(c, String.format("%05.2f", meters / 1000), 440, 512, 44, 72);
      digits(c, "" + Math.round(velocity() * 3.6), 910, 512, 44, 72);
      long s = driveMs / 1000;
      digits(c, String.format("%02d:%02d", s / 60, s % 60), 1390, 512, 44, 72);
      int bars = (int) Math.ceil(16 * remain / (deluxe ? 3000 : 1600));
      for (int i = 0; i < 16; i++) {
        p.setColor(i < bars ? 0xff52f0b4 : 0xff1b2740);
        c.drawRect(1458 + i * 26, 520, 1478 + i * 26, 580, p);
      }
      text(c, (int) Math.ceil(remain) + " m", 1880, 500, 24, 0xffffc93c, R);

      String[] names = {"주행|(승차)", "지불|(정산)", "빈차|(초기화)",
          "할증|" + (nightMode < 0 ? "자동(" + night() + "%)" : nightMode + "%"),
          "시외|" + (outCity ? "ON" : "OFF"), "요금|" + (deluxe ? "모범 7천" : "중형 4.8천"),
          "모의주행|" + (sim ? "ON" : "TEST"), "소리|" + (sound ? "ON" : "OFF"), "나가기"};
      int[] col = {0xffe0242c, 0xffa37a1c, 0xff178a5a, 0xff4a4f5c, 0xff4a4f5c, 0xff2558b0, 0xff1678a8, 0xff1d6e5c, 0xff3a3f4a};
      for (int i = 0; i < 9; i++) {
        box(c, bx[i], 625, bw[i], 85, col[i], 0xaaffffff);
        String[] a = names[i].split("\\|");
        float mx = bx[i] + bw[i] / 2;
        if (a.length == 1) text(c, a[0], mx, 680, 34, white, C);
        else { text(c, a[0], mx, 662, 32, white, C); text(c, a[1], mx, 699, 30, white, C); }
      }
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
      if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
      float x = (e.getX() - dx) / scale, y = (e.getY() - dy) / scale;
      if (y > 610) for (int i = 0; i < 9; i++) if (x >= bx[i] && x <= bx[i] + bw[i]) { press(i); invalidate(); break; }
      return true;
    }
  }
}
