package archfixture;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;

/** Reads the time in every way the clock rule forbids (six violations). */
public class SystemTimeUser {

    Object[] now() {
        return new Object[] {Instant.now(), LocalDate.now(ZoneOffset.UTC), System.currentTimeMillis(), new Date(),
            Calendar.getInstance(), new GregorianCalendar()};
    }

    long allowed() {
        return System.nanoTime();
    }
}
