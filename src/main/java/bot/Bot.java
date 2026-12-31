package bot;
import android.accessibilityservice.*;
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
    private Button play;
    private boolean on;
    private String last = "";

    @Override protected void onServiceConnected() {
        wm = getSystemService(WindowManager.class);
        bar = new LinearLayout(this);
        play = new Button(this);
        play.setText("Iniciar");
        play.setOnClickListener(v -> toggle(!on));
        bar.addView(play);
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

    private void toggle(boolean v) {
        on = v;
        play.setText(on ? "Parar" : "Iniciar");
        h.removeCallbacksAndMessages(null);
        last = "";
        tried.clear();
        if (on) h.postDelayed(this::step, 800);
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
        int w = b.getWidth(), ht = b.getHeight();
        // Janela "Jogar!": X vermelho e botão rosa
        if (is(b, .924f, .229f, 345, 15, .6f, .8f) && is(b, .32f, .585f, 315, 345, .6f, .9f)
                && is(b, .68f, .585f, 315, 345, .6f, .9f)) {
            last = "";
            Path tap = new Path();
            tap.moveTo(w * .5f, ht * .603f);
            gesture(tap, 60);
            return;
        }
        // Acha o tabuleiro pelo fundo azul escuro
        int[] nx = new int[w], ny = new int[ht];
        float[] hsv = new float[3];
        for (int yy = ht / 5; yy < ht * .82f; yy += 4)
            for (int xx = 0; xx < w; xx += 4) {
                Color.colorToHSV(b.getPixel(xx, yy), hsv);
                if (hsv[0] >= 198 && hsv[0] <= 218 && hsv[1] >= .45f && hsv[1] <= .8f
                        && hsv[2] >= .3f && hsv[2] <= .65f) { nx[xx]++; ny[yy]++; }
            }
        int[] ex = edges(nx, w / 80), ey = edges(ny, w / 80);
        if (ex == null || ey == null) return;
        float s = w * .1073f, sy = w * .1163f, e = w * .011f;
        int cols = Math.round((ex[1] - ex[0] - 2 * e) / s), rows = Math.round((ey[1] - ey[0] - 2 * e) / sy);
        if (cols < 3 || cols > 9 || rows < 3 || rows > 11) return;
        float x = ex[0] + e + s / 2, y = ey[0] + e + sy / 2;
        int[][] g = new int[rows][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) g[r][c] = color(b, x + c * s, y + r * sy, s);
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
        path.moveTo(x + m[1] * s, y + m[0] * sy);
        path.lineTo(x + m[4] * s, y + m[3] * sy);
        gesture(path, 180);
    }

    private void gesture(Path path, int ms) {
        dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, ms)).build(), null, null);
    }

    private int[] edges(int[] n, int min) {
        int a = -1, z = -1;
        for (int i = 0; i < n.length; i++)
            if (n[i] >= Math.max(min, 6)) { if (a < 0) a = i; z = i; }
        return a < 0 ? null : new int[]{a, z};
    }

    private boolean is(Bitmap b, float fx, float fy, int from, int to, float sat, float val) {
        float[] c = new float[3];
        Color.colorToHSV(b.getPixel((int) (b.getWidth() * fx), (int) (b.getHeight() * fy)), c);
        boolean hue = from <= to ? c[0] >= from && c[0] <= to : c[0] >= from || c[0] <= to;
        return hue && c[1] >= sat && c[2] >= val;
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
                if (hsv[1] < 0.6f || hsv[2] < 0.7f) continue;
                float t = hsv[0];
                int k = t < 14 || t >= 340 ? 0 : t < 40 ? 1 : t < 70 ? 2 : t < 160 ? 3
                    : t < 250 ? 4 : 5;
                n[k]++;
            }
        int k = 0;
        for (int i = 1; i < 6; i++) if (n[i] > n[k]) k = i;
        return n[k] >= 20 ? k : -1;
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
