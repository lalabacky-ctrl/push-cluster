package android.car;

import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;

/** Bản giả để kiểm thử; tên lớp và chữ ký theo dịch vụ xe của Android 9. */
public final class Car {
    public static final CarPropertyManager properties = new CarPropertyManager();
    /** Máy không phải ô tô thì createCar trả về null. */
    public static boolean available;
    /** Dịch vụ xe treo thì nhận lời nối mà không trả lời. */
    public static boolean silent;
    /** Dịch vụ xe chưa sẵn sàng thì không đưa danh sách tín hiệu. */
    public static boolean unprepared;
    /** Kết nối gần nhất, để giả lập lúc dịch vụ xe dừng. */
    public static ServiceConnection last;

    private final ServiceConnection connection;
    private boolean connected;

    private Car(ServiceConnection connection) { this.connection = connection; }

    public static Car createCar(Context context, ServiceConnection connection, Handler handler) {
        return available ? new Car(connection) : null;
    }

    public void connect() {
        connected = true;
        last = connection;
        if (!silent) connection.onServiceConnected(null, null);
    }

    public void disconnect() { connected = false; }

    public Object getCarManager(String service) {
        if (!connected || !service.equals("property")) throw new IllegalStateException(service);
        return unprepared ? null : properties;
    }
}
