package bot;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;

public class Main extends Activity {
    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        Button b = new Button(this);
        b.setText("Ativar CandyBot na Acessibilidade");
        b.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        setContentView(b);
    }
}
