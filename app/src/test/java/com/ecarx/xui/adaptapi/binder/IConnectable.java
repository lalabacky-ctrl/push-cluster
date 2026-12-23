package com.ecarx.xui.adaptapi.binder;

/** Bản giả để kiểm thử; tên lớp và chữ ký theo thư viện có sẵn trên xe. */
public interface IConnectable {
    void registerConnectWatcher(IConnectWatcher watcher);

    void connect();

    interface IConnectWatcher {
        void onConnected();

        void onDisConnected();
    }
}
