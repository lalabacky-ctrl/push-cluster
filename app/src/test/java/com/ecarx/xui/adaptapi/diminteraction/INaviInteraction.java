package com.ecarx.xui.adaptapi.diminteraction;

import java.util.List;

/** Bản giả để kiểm thử; tên lớp và chữ ký theo thư viện có sẵn trên xe. */
public interface INaviInteraction {
    int NAVIGATION_STATUS_GUIDING = 2;

    void notifyNavigationStatus(int status);

    void notifyTurnByTurnStarted();

    void updateNavigationInfo(INavigationInfo info);

    void updateTurnByTurnArrow(int turnId);

    void updateDistanceToNextGuidancePoint(int meters);

    void updateNextGuidancePointName(String name);

    void updateDriveDirection(int direction);

    void notifyTurnByTurnStopped();

    void updateAddresses(int type, List<?> addresses);

    interface INavigationInfo {
        int getNavigationStatus();

        int getNavigationTurnId();

        byte[] getNavigationTurnSVG();

        String getNextGuidancePointName();

        long getDistanceToNextGuidancePoint();

        long getDistanceToDestination();

        long getETA();

        int getDrivingDirection();

        int getMuteState();

        int getDayNightMode();

        Object[] getLaneInfo();

        Object getRoadCameraInfo();
    }
}
