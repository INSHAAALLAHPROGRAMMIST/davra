package org.telegram.fork.tools;

/** The text side of the owner's export of their own data. */
public final class ExportText {

    private static final int MAX_NAME = 60;
    private static final String DELAY = "TAKEOUT_INIT_DELAY_";

    private ExportText() {
    }

    /** One line of a table file, without the line end. */
    public static String csv(String... cells) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                out.append(',');
            }
            String cell = cells[i] == null ? "" : cells[i];
            // spreadsheets run a cell that starts like a formula; a phone number with a plus is only a number
            if (!cell.isEmpty() && ("=@\t\r".indexOf(cell.charAt(0)) >= 0
                    || "+-".indexOf(cell.charAt(0)) >= 0 && !cell.substring(1).matches("[0-9 ]*"))) {
                cell = "'" + cell;
            }
            if (cell.indexOf(',') >= 0 || cell.indexOf('"') >= 0 || cell.indexOf('\n') >= 0 || cell.indexOf('\r') >= 0) {
                cell = '"' + cell.replace("\"", "\"\"") + '"';
            }
            out.append(cell);
        }
        return out.toString();
    }

    /** A file name for a chat that is safe everywhere and, thanks to the id, unlike any other. */
    public static String fileName(String title, long id) {
        String name = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (name.length() > MAX_NAME) {
            int end = MAX_NAME;
            // not between the two halves of an emoji
            if (Character.isHighSurrogate(name.charAt(end - 1))) {
                end--;
            }
            name = name.substring(0, end).trim();
        }
        if (name.matches("\\.*")) {
            name = "chat";
        }
        return name + " " + id;
    }

    /** @return the seconds the server asks to wait before the export may start, or 0 for any other error. */
    public static int waitSeconds(String error) {
        if (error == null || !error.startsWith(DELAY)) {
            return 0;
        }
        try {
            return Integer.parseInt(error.substring(DELAY.length()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Whether a message belongs in the export. One whose chat or sender forbids copying, and one that is meant to
     * disappear, is left out.
     */
    public static boolean keeps(boolean protectedContent, int lifetime, boolean selfDestructingMedia) {
        return !protectedContent && lifetime == 0 && !selfDestructingMedia;
    }
}
