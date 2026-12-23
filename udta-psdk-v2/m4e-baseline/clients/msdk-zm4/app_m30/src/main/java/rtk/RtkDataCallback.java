package rtk;

import androidx.annotation.NonNull;

public interface RtkDataCallback {
    void onDataReceived(@NonNull MaicroRtkPosition data);
}
