package bot;
import android.accessibilityservice.*;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.*;

public class Bot extends AccessibilityService {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Set<String> tried = new HashSet<>();
    private WindowManager wm;
    private LinearLayout bar;
    private View layer;
    private Button play;
    private boolean on;
    private String last = "";
    private final float[] px = new float[3], py = new float[3];
    private int taps;

    @Override protected void onServiceConnected() {
        wm = getSystemService(WindowManager.class);
        bar = new LinearLayout(this);
        play = new Button(this);
        play.setText("Iniciar");
        play.setOnClickListener(v -> toggle(!on));
        Button cal = new Button(this);
        cal.setText("Calibrar");
        cal.setOnClickListener(v -> calibrate());
        bar.addView(play);
        bar.addView(cal);
        WindowManager.LayoutParams p = params(-2, -2);
        p.gravity = Gravity.TOP | Gravity.START;
        wm.addView(bar, p);
    }

    private WindowManager.LayoutParams params(int w, int hg) {
        return new WindowManager.LayoutParams(w, hg,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void toggle(boolean v) {
        if (v && !getSharedPreferences("c", 0).contains("cols")) { toast("Calibre primeiro"); return; }
        on = v;
        play.setText(on ? "Parar" : "Iniciar");
        h.removeCallbacksAndMessages(null);
        last = "";
        tried.clear();
        if (on) h.postDelayed(this::step, 800);
    }

    private void calibrate() {
        toggle(false);
        if (layer != null) return;
        taps = 0;
        layer = new View(this);
        layer.setBackgroundColor(0x33000000);
        layer.setOnTouchListener((v, e) -> {
            if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
            px[taps] = e.getRawX();
            py[taps] = e.getRawY();
            taps++;
            if (taps == 1) toast("2/3: casa à DIREITA dessa");
            else if (taps == 2) toast("3/3: casa de baixo, na direita");
            else save();
            return true;
        });
        wm.addView(layer, params(-1, -1));
        toast("1/3: toque no centro da casa de cima, à esquerda");
    }

    private void save() {
        wm.removeView(layer);
        layer = null;
        float c = Math.abs(px[1] - px[0]);
        int cols = c < 20 ? 0 : Math.round((px[2] - px[0]) / c) + 1;
        int rows = c < 20 ? 0 : Math.round((py[2] - py[0]) / c) + 1;
        if (cols < 3 || cols > 9 || rows < 3 || rows > 11) { toast("Calibração inválida, repita"); return; }
        getSharedPreferences("c", 0).edit().putFloat("x", px[0]).putFloat("y", py[0])
            .putFloat("s", c).putInt("cols", cols).putInt("rows", rows).apply();
        toast("Tabuleiro " + cols + "x" + rows);
    }

    private void step() {
        if (!on) return;
        h.postDelayed(this::step, 1500);
        AccessibilityNodeInfo root = getRootInActiveWindow();
        // Só age com o Candy Crush na frente
        if (root == null || !String.valueOf(root.getPackageName()).startsWith("com.king.candycrush")) return;
        takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult r) {
                Bitmap hw = Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                Bitmap b = hw.copy(Bitmap.Config.ARGB_8888, false);
                hw.recycle();
                r.getHardwareBuffer().close();
                if (on) play(b);
                b.recycle();
            }
            @Override public void onFailure(int code) { }
        });
    }

    private void play(Bitmap b) {
        SharedPreferences p = getSharedPreferences("c", 0);
        float x = p.getFloat("x", 0), y = p.getFloat("y", 0), s = p.getFloat("s", 0);
        int cols = p.getInt("cols", 9), rows = p.getInt("rows", 9);
        int[][] g = new int[rows][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) g[r][c] = color(b, x + c * s, y + r * s, s);
        String now = Arrays.deepToString(g);
        // Espera o tabuleiro parar de se mexer
        if (!now.equals(last)) { last = now; tried.clear(); return; }
        int best = 0;
        int[] m = null;
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                for (int d = 0; d < 2; d++) {
                    int r2 = r + d, c2 = c + 1 - d;
                    if (r2 >= rows || c2 >= cols) continue;
                    int a = g[r][c], z = g[r2][c2];
                    if (a < 0 || z < 0 || a == z || tried.contains("" + r + "," + c + "," + d)) continue;
                    g[r][c] = z; g[r2][c2] = a;
                    int sc = score(g, r, c) + score(g, r2, c2);
                    g[r][c] = a; g[r2][c2] = z;
                    if (sc > 0 && sc + r > best) { best = sc + r; m = new int[]{r, c, d, r2, c2}; }
                }
        if (m == null) return;
        tried.add("" + m[0] + "," + m[1] + "," + m[2]);
        Path path = new Path();
        path.moveTo(x + m[1] * s, y + m[0] * s);
        path.lineTo(x + m[4] * s, y + m[3] * s);
        dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, 180)).build(), null, null);
    }

    // 0 vermelho, 1 laranja, 2 amarelo, 3 verde, 4 azul, 5 roxo, -1 desconhecido
    private int color(Bitmap b, float cx, float cy, float s) {
        int[] n = new int[6];
        float[] hsv = new float[3];
        for (int i = -4; i <= 4; i++)
            for (int j = -4; j <= 4; j++) {
                int x = (int) (cx + i * s / 16), y = (int) (cy + j * s / 16);
                if (x < 0 || y < 0 || x >= b.getWidth() || y >= b.getHeight()) continue;
                Color.colorToHSV(b.getPixel(x, y), hsv);
                if (hsv[1] < 0.6f || hsv[2] < 0.55f) continue;
                float t = hsv[0];
                int k = t < 14 || t >= 340 ? 0 : t < 40 ? 1 : t < 70 ? 2 : t < 160 ? 3
                    : t < 250 ? 4 : 5;
                n[k]++;
            }
        int k = 0;
        for (int i = 1; i < 6; i++) if (n[i] > n[k]) k = i;
        return n[k] >= 24 ? k : -1;
    }

    private int line(int[][] g, int r, int c, int dr, int dc) {
        int n = 1;
        for (int sign = -1; sign <= 1; sign += 2)
            for (int i = 1; ; i++) {
                int y = r + dr * i * sign, x = c + dc * i * sign;
                if (y < 0 || x < 0 || y >= g.length || x >= g[0].length || g[y][x] != g[r][c]) break;
                n++;
            }
        return n;
    }

    private int score(int[][] g, int r, int c) {
        int a = line(g, r, c, 0, 1), v = line(g, r, c, 1, 0);
        if (a >= 5 || v >= 5) return 100;
        if (a >= 3 && v >= 3) return 60;
        int l = Math.max(a, v);
        return l == 4 ? 40 : l == 3 ? 10 : 0;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { toggle(false); }
}
