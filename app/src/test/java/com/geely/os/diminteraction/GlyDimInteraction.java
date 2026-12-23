package com.geely.os.diminteraction;

import android.content.Context;
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction;
import com.ecarx.xui.adaptapi.diminteraction.INaviInteraction;

/** Bản giả để kiểm thử: thư viện riêng của Geely, cùng tên hàm với ECARX. */
public class GlyDimInteraction {
    /** false như trên phần lớn xe. */
    public static boolean available;

    public static GlyDimInteraction create(Context context) {
        return new GlyDimInteraction();
    }

    public INaviInteraction getNaviInteraction() {
        return available ? new DimInteraction() : null;
    }
}
