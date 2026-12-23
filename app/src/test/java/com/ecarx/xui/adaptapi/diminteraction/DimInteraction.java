package com.ecarx.xui.adaptapi.diminteraction;

import android.content.Context;
import com.ecarx.xui.adaptapi.binder.IConnectable;
import java.util.ArrayList;
import java.util.List;

/** Bản giả để kiểm thử: ghi lại mọi lệnh app gửi tới cụm đồng hồ. */
public class DimInteraction implements IConnectable, INaviInteraction {
    public static final List<String> calls = new ArrayList<>();
    public static DimInteraction last;
    /** false: dịch vụ DIM chưa sẵn sàng. */
    public static boolean available = true;
    /** Tên lệnh sẽ báo lỗi. */
    public static String failing;

    public IConnectWatcher watcher;

    public static DimInteraction create(Context context) {
        last = new DimInteraction();
        return last;
    }

    public INaviInteraction getNaviInteraction() {
        return available ? this : null;
    }

    private static void record(String name, Object... args) {
        if (name.equals(failing)) throw new IllegalStateException("DIM hỏng");
        List<String> texts = new ArrayList<>();
        for (Object a : args) texts.add(String.valueOf(a));
        calls.add(name + "(" + String.join(", ", texts) + ")");
    }

    @Override public void registerConnectWatcher(IConnectWatcher watcher) { this.watcher = watcher; }
    @Override public void connect() { }
    @Override public void notifyNavigationStatus(int status) { record("notifyNavigationStatus", status); }
    @Override public void updateTurnByTurnArrow(int turnId) { record("updateTurnByTurnArrow", turnId); }
    @Override public void updateDistanceToNextGuidancePoint(int meters) { record("updateDistanceToNextGuidancePoint", meters); }
    @Override public void updateNextGuidancePointName(String name) { record("updateNextGuidancePointName", name); }
    @Override public void updateDriveDirection(int direction) { record("updateDriveDirection", direction); }
    @Override public void notifyTurnByTurnStarted() { record("notifyTurnByTurnStarted"); }
    @Override public void notifyTurnByTurnStopped() { record("notifyTurnByTurnStopped"); }
    @Override public void updateAddresses(int type, List<?> addresses) { record("updateAddresses", type, addresses); }

    @Override public void updateNavigationInfo(INavigationInfo i) {
        // Đọc đủ mọi trường như cluster thật: proxy trả sai kiểu ở đâu thì lộ ra ở đó.
        if (i.getNavigationTurnSVG() != null && i.getNavigationTurnSVG().length > 0) throw new AssertionError("SVG");
        if (i.getLaneInfo().length != 0 || i.getRoadCameraInfo() != null) throw new AssertionError("làn đường, camera");
        if (i.getDrivingDirection() + i.getMuteState() + i.getDayNightMode() != 0) throw new AssertionError("hướng xe, tiếng, ngày đêm");
        if (!i.equals(i) || i.hashCode() != i.hashCode() || i.toString().isEmpty()) throw new AssertionError("hàm của Object");
        record("updateNavigationInfo", "status=" + i.getNavigationStatus(), "turn=" + i.getNavigationTurnId(),
                i.getDistanceToNextGuidancePoint() + " m", "còn " + i.getDistanceToDestination() + " m", i.getETA() + " s",
                "\"" + i.getNextGuidancePointName() + "\"");
    }
}
