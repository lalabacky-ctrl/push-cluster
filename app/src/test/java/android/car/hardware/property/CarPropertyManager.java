package android.car.hardware.property;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Bản giả để kiểm thử. */
public class CarPropertyManager {
    public final Map<Integer, Object> values = new TreeMap<>();
    /** Giá trị app đã ghi, theo thứ tự. */
    public final List<Object> written = new ArrayList<>();
    /** Lỗi sẽ báo khi ghi. */
    public RuntimeException failure;

    public List<Config> getPropertyList() {
        List<Config> list = new ArrayList<>();
        for (Integer id : values.keySet()) list.add(new Config(id, values.get(id).getClass()));
        return list;
    }

    public Value getProperty(Class<?> type, int id, int area) {
        if (type != values.get(id).getClass()) throw new IllegalArgumentException("sai kiểu");
        return new Value(values.get(id));
    }

    public void setProperty(Class<?> type, int id, int area, Object value) {
        if (failure != null) throw failure;
        if (type != values.get(id).getClass() || !type.isInstance(value)) throw new IllegalArgumentException("sai kiểu");
        written.add(value);
    }

    public static class Config {
        private final int id;
        private final Class<?> type;

        Config(int id, Class<?> type) { this.id = id; this.type = type; }

        public int getPropertyId() { return id; }
        public Class<?> getPropertyType() { return type; }
    }

    public static class Value {
        private final Object value;

        Value(Object value) { this.value = value; }

        public Object getValue() { return value; }
    }
}
