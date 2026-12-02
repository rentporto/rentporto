package pt.rentporto.booking.testing;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Category codes for the tests that share the database.
 */
public final class CategoryCodes {

    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final AtomicInteger NEXT = new AtomicInteger();

    private CategoryCodes() {
    }

    /**
     * A code that no other test uses. It always starts with {@code Q}, which no ACRISS class has, so it never clashes
     * with a real category.
     *
     * @return the code
     */
    public static String unique() {
        int n = NEXT.getAndIncrement();
        int size = LETTERS.length();
        return "Q" + LETTERS.charAt(n / (size * size) % size) + LETTERS.charAt(n / size % size)
                + LETTERS.charAt(n % size);
    }
}
