package com.ecarx.xui.adaptapi.diminteraction;

import java.util.List;

/** Bản giả để kiểm thử; tên lớp và chữ ký theo thư viện có sẵn trên xe. */
public interface INaviInteraction {
    int NAVIGATION_STATUS_GUIDING = 2;

    void notifyNavigationStatus(int status);

    void notifyTurnByTurnStarted();

    void notifyTurnByTurnStopped();

    void updateNavigationInfo(INavigationInfo info);

    void updateTurnByTurnArrow(int turnId);

    void updateDistanceToNextGuidancePoint(int meters);

    void updateDistanceToDestination(int meters);

    void updateTotalDistanceToDestination(int meters);

    void updateETA(int seconds);

    void updateNextGuidancePointName(String name);

    void updateDriveDirection(int direction);

    void updateAddresses(int type, List<?> addresses);

    void registerNavigationInteractionCallback(INavigationInteractionCallback callback);

    void unregisterNavigationInteractionCallback(INavigationInteractionCallback callback);

    interface INavigationInteractionCallback {
        void onDoInteractionAction(int action, Object address);
    }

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
