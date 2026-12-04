package com.chaopai.callsheet.engine;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 拍摄日序号 ↔ 日历日期/星期。restEveryShootDays>0 时每拍 N 个拍摄日插入 1 个休息日。 */
public final class DateUtil {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final List<String> WEEKDAYS = List.of("周一", "周二", "周三", "周四", "周五", "周六", "周日");

    private DateUtil() {}

    public static LocalDate dateOf(LocalDate start, int shootDayIndex, int restEvery) {
        long offset = shootDayIndex;
        if (restEvery > 0) {
            offset += shootDayIndex / restEvery;
        }
        return start.plusDays(offset);
    }

    public static String iso(LocalDate d) {
        return d.format(ISO);
    }

    public static String weekday(LocalDate d) {
        return WEEKDAYS.get(d.getDayOfWeek().getValue() - 1);
    }

    /** 分钟数（可超过 1440，表示跨到次日）格式化为 HH:mm 或“次日HH:mm”。 */
    public static String clock(int minutesFromMidnight) {
        int dayShift = Math.floorDiv(minutesFromMidnight, 1440);
        int m = Math.floorMod(minutesFromMidnight, 1440);
        String hhmm = String.format("%02d:%02d", m / 60, m % 60);
        return dayShift > 0 ? "次日" + hhmm : hhmm;
    }

    /** 向上取整到 15 分钟。 */
    public static int roundUp15(int minutes) {
        return ((minutes + 14) / 15) * 15;
    }
}
