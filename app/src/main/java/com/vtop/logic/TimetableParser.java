package com.vtop.logic;

import com.vtop.models.CourseSession;
import com.vtop.models.TimetableModel;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TimetableParser {

    private static final String TAG = "SYNC_PARSER";

    // Entry point
    public static TimetableModel parse(String html) {
        TimetableModel timetable = new TimetableModel();

        String[] days = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
        for (String day : days) {
            timetable.scheduleMap.put(day, new ArrayList<>());
        }

        if (html == null || html.isEmpty()) return timetable;

        try {
            Document doc = Jsoup.parse(html);

            // 1. Build course info lookup
            List<CourseInfo> courseInfoList = getCourseInfo(doc);

            // Populate courseStartDates and registeredCourses
            for (CourseInfo info : courseInfoList) {
                if (info.attendanceDate != null && !info.attendanceDate.isEmpty()) {
                    timetable.courseStartDates.put(info.courseCode + "|" + info.compKey, info.attendanceDate);
                }
                timetable.registeredCourses.add(
                        new TimetableModel.RegisteredCourse(info.courseCode, info.courseName, info.courseType, info.credits, info.slot)
                );
            }

            // 2. Locate timetable grid
            Element timeTableGrid = doc.getElementById("timeTableStyle");
            if (timeTableGrid == null) {
                Log.e(TAG, "timeTableStyle element not found");
                return timetable;
            }

            Elements allRows = timeTableGrid.select("tr");
            if (allRows.size() < 4) return timetable;

            // 3. Extract real server timing headers
            List<String> theoryTimings = buildTimings(allRows.get(0), allRows.get(1));
            List<String> labTimings    = buildTimings(allRows.get(2), allRows.get(3));

            Map<String, String> dayMapping = new HashMap<>();
            dayMapping.put("MON", "Monday");    dayMapping.put("TUE", "Tuesday");
            dayMapping.put("WED", "Wednesday"); dayMapping.put("THU", "Thursday");
            dayMapping.put("FRI", "Friday");    dayMapping.put("SAT", "Saturday");
            dayMapping.put("SUN", "Sunday");

            // 4. Parse each day
            for (int i = 4; i < allRows.size(); i += 2) {
                Element theoryRow = allRows.get(i);
                Elements theoryCells = theoryRow.select("td");
                if (theoryCells.isEmpty()) continue;

                String dayAbbr = theoryCells.get(0).text().trim();
                String dayName = dayMapping.getOrDefault(dayAbbr, dayAbbr);
                if (!timetable.scheduleMap.containsKey(dayName)) continue;

                parseSlots(theoryCells, 2, theoryTimings, dayName, timetable, courseInfoList);

                if (i + 1 < allRows.size()) {
                    Elements labCells = allRows.get(i + 1).select("td");
                    parseSlots(labCells, 1, labTimings, dayName, timetable, courseInfoList);
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error parsing timetable", e);
        }

        return timetable;
    }

    // -------------------------------------------------------------------------
    // Build timing list
    // -------------------------------------------------------------------------

    private static List<String> buildTimings(Element startRow, Element endRow) {
        List<String> timings = new ArrayList<>();
        Elements starts = startRow.select("td");
        Elements ends   = endRow.select("td");

        for (int i = 2; i < starts.size(); i++) {
            String start = starts.get(i).text().trim();
            String end = (i - 1 < ends.size()) ? ends.get(i - 1).text().trim() : "";
            if (start.equalsIgnoreCase("Lunch")) {
                timings.add("Lunch");
            } else if (start.equals("-") || end.equals("-")) {
                timings.add("-");
            } else {
                timings.add(start + " - " + end);
            }
        }
        return timings;
    }

    // -------------------------------------------------------------------------
    // Parse one row of slots
    // -------------------------------------------------------------------------

    private static void parseSlots(
            Elements cells,
            int startCellIndex,
            List<String> timings,
            String dayName,
            TimetableModel timetable,
            List<CourseInfo> courseInfoList
    ) {
        int gridIndex = 0;
        for (int j = startCellIndex; j < cells.size(); j++) {
            Element cell    = cells.get(j);
            String cellText = cell.text().trim();
            int colSpan     = cell.hasAttr("colspan") ? Integer.parseInt(cell.attr("colspan")) : 1;

            if (isValidCourseString(cellText) && gridIndex < timings.size()) {
                String timeSlot = calculateTimeSlot(timings, gridIndex, colSpan);

                CourseSession session = resolveCourseData(cellText, timeSlot, courseInfoList);

                List<CourseSession> dayList = timetable.scheduleMap.get(dayName);
                if (dayList != null) {
                    dayList.add(session);
                }
            }

            gridIndex += colSpan;
        }
    }

    private static String calculateTimeSlot(List<String> timings, int gridIndex, int colSpan) {
        String timeSlot = timings.get(gridIndex);
        if (colSpan > 1) {
            int endIndex = gridIndex + colSpan - 1;
            if (endIndex < timings.size()) {
                try {
                    String startStr = timeSlot.split(" - ")[0].trim();
                    String endStr   = timings.get(endIndex).split(" - ")[1].trim();
                    timeSlot = startStr + " - " + endStr;
                } catch (Exception ignored) {}
            }
        }
        return timeSlot;
    }

    private static boolean isValidCourseString(String text) {
        return !text.equals("-")
                && !text.equals("--")
                && !text.equalsIgnoreCase("Lunch")
                && text.length() >= 8
                && text.contains("-");
    }

    // -------------------------------------------------------------------------
    // Course info class
    // -------------------------------------------------------------------------

    private static class CourseInfo {
        String courseCode;
        String courseName;
        String courseType;
        double credits;
        String slot;
        String venue;
        String faculty;
        String classId;
        String attendanceDate;
        String compKey;

        CourseInfo(String courseCode, String courseName, String courseType, double credits,
                   String slot, String venue, String faculty, String classId,
                   String attendanceDate, String compKey) {
            this.courseCode = courseCode;
            this.courseName = courseName;
            this.courseType = courseType;
            this.credits    = credits;
            this.slot       = slot;
            this.venue      = venue;
            this.faculty    = faculty;
            this.classId    = classId;
            this.attendanceDate = attendanceDate;
            this.compKey  = compKey;
        }
    }

    private static List<CourseInfo> getCourseInfo(Document doc) {
        List<CourseInfo> list = new ArrayList<>();
        Element infoTable = doc.selectFirst("#studentDetailsList table");
        if (infoTable == null) {
            infoTable = doc.selectFirst("table.tt-table");
        }
        if (infoTable == null) return list;

        Elements rows = infoTable.select("tbody > tr");
        if (rows.isEmpty()) {
            rows = infoTable.select("tr");
        }

        for (Element row : rows) {
            Elements cells = row.select("> td");
            if (cells.isEmpty()) {
                cells = row.select("td");
            }
            if (cells.size() < 10) continue;

            try {
                // VTOP added a leading "Select" checkbox column (td[0]); offset by +1 when present
                boolean hasCheckboxCol = cells.get(0).selectFirst("input[type=checkbox]") != null
                        || cells.get(0).text().trim().isEmpty();
                int off = hasCheckboxCol ? 1 : 0;

                if (cells.size() <= 8 + off) continue;

                // Course cell (was td[2], now td[3])
                Element courseCell = cells.get(2 + off);
                Elements courseBlocks = courseCell.select("div, p");

                String fullCourseStr;
                String rawCourseType = "";
                if (!courseBlocks.isEmpty()) {
                    fullCourseStr = courseBlocks.get(0).text().trim();
                    if (courseBlocks.size() >= 2) {
                        rawCourseType = courseBlocks.get(1).text().trim();
                    }
                } else {
                    fullCourseStr = courseCell.text().trim();
                }

                String[] cParts = fullCourseStr.split(" - ", 2);
                if (cParts.length < 2) continue;

                String courseCode = cParts[0].trim();
                String courseName = cParts[1].trim();

                String parsedType = "TH";
                if (!rawCourseType.isEmpty()) {
                    String rawType = rawCourseType.toUpperCase();
                    if      (rawType.contains("EMBEDDED THEORY"))  parsedType = "ETH";
                    else if (rawType.contains("EMBEDDED LAB"))     parsedType = "ELA";
                    else if (rawType.contains("EMBEDDED PROJECT")) parsedType = "EPJ";
                    else if (rawType.contains("THEORY"))           parsedType = "TH";
                    else if (rawType.contains("LAB"))              parsedType = "LO";
                    else if (rawType.contains("PROJECT"))          parsedType = "PJT";
                }

                // L T P J C cell (was td[3], now td[4])
                double credits = 0.0;
                String ltpjc = cells.get(3 + off).text().trim();
                String[] creditTokens = ltpjc.split("\\s+");
                if (creditTokens.length > 0) {
                    try {
                        credits = Double.parseDouble(creditTokens[creditTokens.length - 1]);
                    } catch (NumberFormatException ignored) {}
                }

                boolean isLabComp = parsedType.contains("L") || parsedType.contains("P");
                String compKey = isLabComp ? "LAB" : "THEORY";

                // Class Nbr cell (was td[6], now td[7])
                Element classIdCell = cells.get(6 + off);
                Element classBlock = classIdCell.selectFirst("div, p");
                String classId = (classBlock != null) ? classBlock.text().trim() : classIdCell.text().trim();

                // Slot - Venue cell (was td[7], now td[8])
                String slot = "N/A", venue = "N/A";
                Element venueCell = cells.get(7 + off);
                Elements venueBlocks = venueCell.select("div, p");
                if (venueBlocks.size() >= 2) {
                    slot  = venueBlocks.get(0).text().replace("-", "").trim();
                    venue = venueBlocks.get(1).text().trim();
                } else {
                    String venueText = venueCell.text();
                    if (venueText.contains("-")) {
                        String[] vParts = venueText.split("-", 2);
                        slot  = vParts[0].trim();
                        venue = vParts[1].trim();
                    }
                }

                // Faculty Details cell (was td[8], now td[9])
                String faculty = "N/A";
                Element facultyCell = cells.get(8 + off);
                Elements facultyBlocks = facultyCell.select("div, p");
                if (!facultyBlocks.isEmpty()) {
                    faculty = facultyBlocks.get(0).text().split("-")[0].trim();
                } else {
                    String fText = facultyCell.text().trim();
                    if (!fText.isEmpty()) {
                        faculty = fText.split("-")[0].trim();
                    }
                }

                // Attendance Date - Type cell (was td[10], now td[11])
                String attendanceDate = null;
                if (cells.size() > 10 + off) {
                    Element dateCell = cells.get(10 + off);
                    Element dateSpan = dateCell.selectFirst("span");
                    if (dateSpan != null) {
                        attendanceDate = dateSpan.text().trim();
                    } else {
                        String fullDateText = dateCell.text();
                        if (fullDateText.contains("- ")) {
                            attendanceDate = fullDateText.split(" - ")[0].trim();
                        } else {
                            attendanceDate = fullDateText.trim();
                        }
                    }
                }

                list.add(new CourseInfo(courseCode, courseName, parsedType, credits,
                        slot, venue, faculty, classId, attendanceDate, compKey));
            } catch (Exception ignored) {}
        }
        return list;
    }

    // -------------------------------------------------------------------------
    // Resolve a grid cell string to a full CourseSession
    // -------------------------------------------------------------------------

    private static CourseSession resolveCourseData(
            String gridText,
            String timeSlot,
            List<CourseInfo> courseInfoList
    ) {
        String[] parts = gridText.split("-");

        if (parts.length < 5) {
            return new CourseSession("Unknown", "N/A", "N/A", "N/A",
                    gridText, "N/A", timeSlot, gridText, "N/A", 0.0);
        }

        String actualSlot    = parts[0].trim();
        String courseCode    = parts[1].trim();
        String courseType    = parts[2].trim();

        StringBuilder venueBuilder = new StringBuilder();
        for (int i = 3; i < parts.length - 1; i++) {
            venueBuilder.append(parts[i].trim());
            if (i < parts.length - 2) {
                venueBuilder.append("-");
            }
        }
        String expectedVenue = venueBuilder.toString();

        String cleanText     = actualSlot + " • " + courseCode + " • "
                + expectedVenue.replace("-", " ");

        for (CourseInfo info : courseInfoList) {
            if (!info.courseCode.equals(courseCode)) continue;

            String cleanGridVenue = expectedVenue.replace(" ", "");
            String cleanInfoVenue = info.venue.replace(" ", "");

            if (cleanGridVenue.equalsIgnoreCase(cleanInfoVenue)) {
                return new CourseSession(info.courseName, courseCode, courseType,
                        actualSlot, info.venue, info.faculty, timeSlot, cleanText, info.classId, info.credits);
            }
        }

        for (CourseInfo info : courseInfoList) {
            if (!info.courseCode.equals(courseCode)) continue;
            if (info.courseType.equalsIgnoreCase(courseType)) {
                return new CourseSession(info.courseName, courseCode, courseType,
                        actualSlot, expectedVenue, info.faculty, timeSlot, cleanText, info.classId, info.credits);
            }
        }

        for (CourseInfo info : courseInfoList) {
            if (info.courseCode.equals(courseCode)) {
                return new CourseSession(info.courseName, courseCode, courseType,
                        actualSlot, expectedVenue, info.faculty, timeSlot, cleanText, info.classId, info.credits);
            }
        }

        Log.w(TAG, "[MATCH FAILED] Could not find ClassID for Grid Text: " + gridText);
        return new CourseSession("Unknown", courseCode, courseType,
                actualSlot, expectedVenue, "N/A", timeSlot, cleanText, "N/A", 0.0);
    }
}