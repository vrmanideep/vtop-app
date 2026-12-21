package com.vtop.utils;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.vtop.core.ReminderManager;
import com.vtop.core.SharedVaultBridge;
import com.vtop.logic.CreditBasketItem;
import com.vtop.logic.CurriculumCourseMapping;
import com.vtop.models.AttendanceModel;
import com.vtop.models.ExamScheduleModel;
import com.vtop.models.TimetableModel;
import com.vtop.models.SemesterOption;
import com.vtop.models.CourseMark;
import com.vtop.models.CourseGrade;
import com.vtop.models.GradeHistoryItem;
import com.vtop.models.CGPASummary;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@SuppressWarnings("SpellCheckingInspection")
public class Vault {

    private static final String TAG = "VTOP_VAULT";
    private static final String SECRET_PREFS = "secret_vtop_prefs";
    private static final String PUBLIC_PREFS = "VTOP_VAULT";
    private static final String APP_PREFS = "VTOP_PREFS";

    private static final String KEY_TIMETABLE = "OFFLINE_TIMETABLE";
    private static final String KEY_TIMETABLE_SEM_PREFIX = "OFFLINE_TIMETABLE_SEM_";
    private static final String KEY_ATTENDANCE = "OFFLINE_ATTENDANCE";
    private static final String KEY_ATT_START_DATES_PREFIX = "ATT_START_DATES_SEM_";
    private static final String KEY_EXAMS = "OFFLINE_EXAMS_JSON";
    private static final String KEY_ATTENDANCE_SEM_PREFIX = "OFFLINE_ATTENDANCE_SEM_";
    private static final String KEY_EXAMS_SEM_PREFIX = "OFFLINE_EXAMS_SEM_";
    private static final String KEY_MARKS_SEM_PREFIX = "OFFLINE_MARKS_SEM_";
    private static final String KEY_OUTINGS = "OFFLINE_OUTINGS";
    private static final String KEY_LAST_SYNC = "LAST_SYNC_TIME";
    private static final String KEY_MODULE_SYNC_PREFIX = "MODULE_SYNC_TS_";
    private static final String KEY_SEM_ID = "SELECTED_SEM_ID";
    private static final String KEY_SEM_NAME = "SELECTED_SEM_NAME";
    private static final String KEY_SEMESTER_OPTIONS = "OFFLINE_SEM_OPTIONS";
    private static final String KEY_MARKS = "OFFLINE_MARKS";
    private static final String KEY_GRADES = "OFFLINE_GRADES";
    private static final String KEY_GRADE_VIEW_SEM_PREFIX = "OFFLINE_GRADE_VIEW_SEM_";
    private static final String KEY_ACADEMIC_CALENDAR_PREFIX = "OFFLINE_ACADEMIC_CALENDAR_";
    private static final String KEY_CALENDAR_SEMESTER_OPTIONS = "OFFLINE_CAL_SEM_OPTIONS";
    private static final String KEY_HISTORY_ITEMS = "OFFLINE_HISTORY_ITEMS";
    private static final String KEY_HISTORY_SUMMARY = "OFFLINE_HISTORY_SUMMARY";
    private static final String KEY_CREDIT_BASKETS = "OFFLINE_CREDIT_BASKETS_V2";
    private static final String KEY_CURRICULUM_COURSE_MAP = "OFFLINE_CURRICULUM_MAP_V1";

    private static final String KEY_GOOGLE_EMAIL = "GOOGLE_EMAIL";
    private static final String KEY_PROMPTED_GOOGLE = "PROMPTED_GOOGLE_SIGNIN";

    private static final Gson GSON = new Gson();

    private static final Type TYPE_STRING_MAP = new TypeToken<HashMap<String, String>>(){}.getType();
    private static final Type TYPE_ATTENDANCE_LIST = new TypeToken<ArrayList<AttendanceModel>>(){}.getType();
    private static final Type TYPE_EXAM_LIST = new TypeToken<ArrayList<ExamScheduleModel>>(){}.getType();
    private static final Type TYPE_OUTING_LIST = new TypeToken<ArrayList<com.vtop.models.OutingModel>>(){}.getType();
    private static final Type TYPE_SEMESTER_LIST = new TypeToken<ArrayList<SemesterOption>>(){}.getType();
    private static final Type TYPE_MARKS_LIST = new TypeToken<ArrayList<CourseMark>>(){}.getType();
    private static final Type TYPE_GRADES_LIST = new TypeToken<ArrayList<CourseGrade>>(){}.getType();
    private static final Type TYPE_HISTORY_LIST = new TypeToken<ArrayList<GradeHistoryItem>>(){}.getType();
    private static final Type TYPE_CREDIT_BASKET_LIST = new TypeToken<ArrayList<CreditBasketItem>>(){}.getType();
    private static final Type TYPE_CURRICULUM_MAP = new TypeToken<HashMap<String, CurriculumCourseMapping>>(){}.getType();
    private static final Type TYPE_CALENDAR_EVENT_LIST = new TypeToken<ArrayList<com.vtop.models.AcademicCalendarEvent>>(){}.getType();

    private static String getStr(Context c, String prefs, String key, String def) {
        return SharedVaultBridge.getString(c, prefs, key, def);
    }

    private static void putStr(Context c, String prefs, String key, String val) {
        SharedVaultBridge.putString(c, prefs, key, val);
    }

    public static void saveNavStyle(Context context, String style) {
        putStr(context, APP_PREFS, "NAV_STYLE", style);
    }

    public static String getNavStyle(Context context) {
        String val = getStr(context, APP_PREFS, "NAV_STYLE", "DOCK");
        return val != null ? val : "DOCK";
    }

    public static void saveRegNo(Context context, String regNo) {
        putStr(context, PUBLIC_PREFS, "PARSED_REG_NO", regNo);
    }

    public static String getRegNo(Context context) {
        String val = getStr(context, PUBLIC_PREFS, "PARSED_REG_NO", "");
        return val != null ? val : "";
    }

    public static void saveGoogleEmail(Context context, String email) {
        putStr(context, PUBLIC_PREFS, KEY_GOOGLE_EMAIL, email);
    }

    public static String getGoogleEmail(Context context) {
        String val = getStr(context, PUBLIC_PREFS, KEY_GOOGLE_EMAIL, "");
        return val != null ? val : "";
    }

    public static void setHasPromptedGoogleSignIn(Context context, boolean prompted) {
        SharedVaultBridge.putBoolean(context, PUBLIC_PREFS, KEY_PROMPTED_GOOGLE, prompted);
    }

    public static boolean hasPromptedGoogleSignIn(Context context) {
        return SharedVaultBridge.getBoolean(context, PUBLIC_PREFS, KEY_PROMPTED_GOOGLE, false);
    }

    public static void saveCredentials(Context context, String regNo, String password) {
        if (SharedVaultBridge.useRemoteVault(context)) {
            Bundle args = new Bundle();
            args.putString("regNo", regNo);
            args.putString("password", password);
            SharedVaultBridge.call(context, "SAVE_CREDENTIALS", null, args);
            return;
        }

        context.getSharedPreferences("vtop_fallback", Context.MODE_PRIVATE).edit().clear().apply();

        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();

            SharedPreferences prefs = EncryptedSharedPreferences.create(context, SECRET_PREFS, masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);

            prefs.edit()
                    .putString("reg_no", regNo.toUpperCase().trim())
                    .putString("password", password.trim())
                    .apply();
        } catch (Exception e) {
            Log.e(TAG, "Encryption failed on save", e);
        }
    }

    public static String[] getCredentials(Context context) {
        if (SharedVaultBridge.useRemoteVault(context)) {
            Bundle res = SharedVaultBridge.call(context, "GET_CREDENTIALS", null, null);
            if (res != null) {
                String reg = res.getString("regNo");
                String pwd = res.getString("password");
                if (reg != null && pwd != null && !reg.trim().isEmpty()) {
                    return new String[]{reg, pwd};
                }
            }
            return new String[]{null, null};
        }

        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();

            SharedPreferences prefs = EncryptedSharedPreferences.create(context, SECRET_PREFS, masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);

            String reg = prefs.getString("reg_no", null);
            String pwd = prefs.getString("password", null);

            if (reg != null && pwd != null && !reg.trim().isEmpty()) {
                return new String[]{reg, pwd};
            }
        } catch (Exception e) {
            Log.e(TAG, "Encryption failed on read", e);
        }
        return new String[]{null, null};
    }

    public static void saveProfile(Context context, Map<String, Map<String, String>> profileData) {
        if (profileData == null) return;
        try {
            JSONObject rootObj = new JSONObject();
            for (Map.Entry<String, Map<String, String>> categoryEntry : profileData.entrySet()) {
                JSONObject categoryObj = new JSONObject();
                for (Map.Entry<String, String> dataEntry : categoryEntry.getValue().entrySet()) {
                    categoryObj.put(dataEntry.getKey(), dataEntry.getValue());
                }
                rootObj.put(categoryEntry.getKey(), categoryObj);
            }
            putStr(context, APP_PREFS, "STUDENT_PROFILE_DATA", rootObj.toString());
        } catch (Exception e) {
            Log.e(TAG, "Failed to serialize and save profile data", e);
        }
    }

    public static Map<String, Map<String, String>> getProfile(Context context) {
        Map<String, Map<String, String>> profileData = new HashMap<>();
        String jsonString = getStr(context, APP_PREFS, "STUDENT_PROFILE_DATA", null);

        if (jsonString != null) {
            try {
                JSONObject rootObj = new JSONObject(jsonString);
                Iterator<String> categoryKeys = rootObj.keys();
                while (categoryKeys.hasNext()) {
                    String category = categoryKeys.next();
                    JSONObject categoryObj = rootObj.getJSONObject(category);
                    Map<String, String> innerMap = new HashMap<>();

                    Iterator<String> innerKeys = categoryObj.keys();
                    while (innerKeys.hasNext()) {
                        String key = innerKeys.next();
                        innerMap.put(key, categoryObj.getString(key));
                    }
                    profileData.put(category, innerMap);
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to parse stored profile data", e);
            }
        }
        return profileData;
    }

    @SuppressLint("ApplySharedPref")
    public static void saveTimetable(Context context, TimetableModel timetable) {
        putStr(context, PUBLIC_PREFS, KEY_TIMETABLE, GSON.toJson(timetable));
    }

    public static TimetableModel getTimetable(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_TIMETABLE, null);
        return json == null ? null : GSON.fromJson(json, TimetableModel.class);
    }

    @SuppressLint("ApplySharedPref")
    public static void saveTimetableForSem(Context context, String semId, TimetableModel timetable) {
        if (semId == null || semId.trim().isEmpty()) return;
        putStr(context, PUBLIC_PREFS, KEY_TIMETABLE_SEM_PREFIX + semId.trim(), GSON.toJson(timetable));
    }

    public static TimetableModel getTimetableForSem(Context context, String semId) {
        if (semId == null || semId.trim().isEmpty()) return null;
        String json = getStr(context, PUBLIC_PREFS, KEY_TIMETABLE_SEM_PREFIX + semId.trim(), null);
        return json == null ? null : GSON.fromJson(json, TimetableModel.class);
    }

    @SuppressLint("ApplySharedPref")
    public static void saveAttendance(Context context, List<AttendanceModel> list) {
        putStr(context, PUBLIC_PREFS, KEY_ATTENDANCE, GSON.toJson(list));
    }

    @SuppressLint("ApplySharedPref")
    public static void saveAttendanceStartDatesForSem(Context context, String semId, Map<String, String> startDates) {
        if (semId == null || semId.trim().isEmpty()) return;
        putStr(context, PUBLIC_PREFS, KEY_ATT_START_DATES_PREFIX + semId.trim(), GSON.toJson(startDates != null ? startDates : new HashMap<String, String>()));
    }

    public static Map<String, String> getAttendanceStartDatesForSem(Context context, String semId) {
        if (semId == null || semId.trim().isEmpty()) return new HashMap<>();
        String json = getStr(context, PUBLIC_PREFS, KEY_ATT_START_DATES_PREFIX + semId.trim(), "{}");
        try {
            Map<String, String> map = GSON.fromJson(json, TYPE_STRING_MAP);
            return map != null ? map : new HashMap<>();
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    public static List<AttendanceModel> getAttendance(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_ATTENDANCE, null);
        if (json == null) return new ArrayList<>();
        return GSON.fromJson(json, TYPE_ATTENDANCE_LIST);
    }

    @SuppressLint("ApplySharedPref")
    public static void saveAttendanceForSem(Context context, String semId, List<AttendanceModel> list) {
        if (semId == null || semId.trim().isEmpty()) return;
        putStr(context, PUBLIC_PREFS, KEY_ATTENDANCE_SEM_PREFIX + semId.trim(), GSON.toJson(list));
    }

    public static List<AttendanceModel> getAttendanceForSem(Context context, String semId) {
        if (semId == null || semId.trim().isEmpty()) return new ArrayList<>();
        String json = getStr(context, PUBLIC_PREFS, KEY_ATTENDANCE_SEM_PREFIX + semId.trim(), "[]");
        try {
            List<AttendanceModel> list = GSON.fromJson(json, TYPE_ATTENDANCE_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveExamSchedule(Context context, List<ExamScheduleModel> exams) {
        putStr(context, PUBLIC_PREFS, KEY_EXAMS, GSON.toJson(exams));
    }

    public static List<ExamScheduleModel> getExamSchedule(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_EXAMS, "[]");
        try {
            List<ExamScheduleModel> list = GSON.fromJson(json, TYPE_EXAM_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            SharedVaultBridge.removeKey(context, PUBLIC_PREFS, KEY_EXAMS);
            return new ArrayList<>();
        }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveOutings(Context context, List<com.vtop.models.OutingModel> outings) {
        putStr(context, PUBLIC_PREFS, KEY_OUTINGS, GSON.toJson(outings));
    }

    public static List<com.vtop.models.OutingModel> getOutings(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_OUTINGS, "[]");
        try {
            List<com.vtop.models.OutingModel> list = GSON.fromJson(json, TYPE_OUTING_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) { return new ArrayList<>(); }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveSemesterOptions(Context context, List<SemesterOption> list) {
        putStr(context, PUBLIC_PREFS, KEY_SEMESTER_OPTIONS, GSON.toJson(list));
    }

    public static List<SemesterOption> getSemesterOptions(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_SEMESTER_OPTIONS, "[]");
        try {
            List<SemesterOption> list = GSON.fromJson(json, TYPE_SEMESTER_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) { return new ArrayList<>(); }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveMarks(Context context, List<CourseMark> list) {
        putStr(context, PUBLIC_PREFS, KEY_MARKS, GSON.toJson(list));
    }

    public static List<CourseMark> getMarks(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_MARKS, "[]");
        try {
            List<CourseMark> list = GSON.fromJson(json, TYPE_MARKS_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) { return new ArrayList<>(); }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveExamScheduleForSem(Context context, String semId, List<ExamScheduleModel> exams) {
        if (semId == null || semId.trim().isEmpty()) return;
        putStr(context, PUBLIC_PREFS, KEY_EXAMS_SEM_PREFIX + semId.trim(), GSON.toJson(exams));
    }

    public static List<ExamScheduleModel> getExamScheduleForSem(Context context, String semId) {
        if (semId == null || semId.trim().isEmpty()) return new ArrayList<>();
        String json = getStr(context, PUBLIC_PREFS, KEY_EXAMS_SEM_PREFIX + semId.trim(), "[]");
        try {
            List<ExamScheduleModel> list = GSON.fromJson(json, TYPE_EXAM_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveMarksForSem(Context context, String semId, List<CourseMark> list) {
        if (semId == null || semId.trim().isEmpty()) return;
        putStr(context, PUBLIC_PREFS, KEY_MARKS_SEM_PREFIX + semId.trim(), GSON.toJson(list));
    }

    public static List<CourseMark> getMarksForSem(Context context, String semId) {
        if (semId == null || semId.trim().isEmpty()) return new ArrayList<>();
        String json = getStr(context, PUBLIC_PREFS, KEY_MARKS_SEM_PREFIX + semId.trim(), "[]");
        try {
            List<CourseMark> list = GSON.fromJson(json, TYPE_MARKS_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveGrades(Context context, List<CourseGrade> list) {
        putStr(context, PUBLIC_PREFS, KEY_GRADES, GSON.toJson(list));
    }

    public static List<CourseGrade> getGrades(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_GRADES, "[]");
        try {
            List<CourseGrade> list = GSON.fromJson(json, TYPE_GRADES_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) { return new ArrayList<>(); }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveGradeViewRawForSem(Context context, String semId, String rawJson) {
        if (semId == null || semId.trim().isEmpty()) return;
        putStr(context, PUBLIC_PREFS, KEY_GRADE_VIEW_SEM_PREFIX + semId.trim(), rawJson != null ? rawJson : "[]");
    }

    public static String getGradeViewRawForSem(Context context, String semId) {
        if (semId == null || semId.trim().isEmpty()) return "[]";
        String val = getStr(context, PUBLIC_PREFS, KEY_GRADE_VIEW_SEM_PREFIX + semId.trim(), "[]");
        return val != null ? val : "[]";
    }

    @SuppressLint("ApplySharedPref")
    public static void saveHistory(Context context, List<GradeHistoryItem> list) {
        putStr(context, PUBLIC_PREFS, KEY_HISTORY_ITEMS, GSON.toJson(list));
    }

    public static List<GradeHistoryItem> getHistory(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_HISTORY_ITEMS, "[]");
        try {
            List<GradeHistoryItem> list = GSON.fromJson(json, TYPE_HISTORY_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) { return new ArrayList<>(); }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveCGPASummary(Context context, CGPASummary summary) {
        putStr(context, PUBLIC_PREFS, KEY_HISTORY_SUMMARY, GSON.toJson(summary));
    }

    public static CGPASummary getCGPASummary(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_HISTORY_SUMMARY, null);
        return json == null ? null : GSON.fromJson(json, CGPASummary.class);
    }

    @SuppressLint("ApplySharedPref")
    public static void saveCreditBaskets(Context context, List<CreditBasketItem> list) {
        putStr(context, PUBLIC_PREFS, KEY_CREDIT_BASKETS, GSON.toJson(list));
    }

    public static List<CreditBasketItem> getCreditBaskets(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_CREDIT_BASKETS, "[]");
        try {
            List<CreditBasketItem> list = GSON.fromJson(json, TYPE_CREDIT_BASKET_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveCurriculumCourseMap(Context context, Map<String, CurriculumCourseMapping> map) {
        putStr(context, PUBLIC_PREFS, KEY_CURRICULUM_COURSE_MAP, GSON.toJson(map != null ? map : new HashMap<String, CurriculumCourseMapping>()));
    }

    public static Map<String, CurriculumCourseMapping> getCurriculumCourseMap(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_CURRICULUM_COURSE_MAP, "{}");
        try {
            Map<String, CurriculumCourseMapping> map = GSON.fromJson(json, TYPE_CURRICULUM_MAP);
            return map != null ? map : new HashMap<>();
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    public static void saveLastSyncTime(Context context) {
        String time = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(new Date());
        long currentMillis = System.currentTimeMillis();
        putStr(context, PUBLIC_PREFS, KEY_LAST_SYNC, time);
        SharedVaultBridge.putLong(context, PUBLIC_PREFS, "LAST_SYNC_TIMESTAMP", currentMillis);
    }

    public static long getLastSyncTimestamp(Context context) {
        return SharedVaultBridge.getLong(context, PUBLIC_PREFS, "LAST_SYNC_TIMESTAMP", 0L);
    }

    public static void saveModuleSyncTimestamp(Context context, String moduleKey) {
        if (moduleKey == null || moduleKey.trim().isEmpty()) return;
        SharedVaultBridge.putLong(
                context,
                PUBLIC_PREFS,
                KEY_MODULE_SYNC_PREFIX + moduleKey.trim().toUpperCase(Locale.ENGLISH),
                System.currentTimeMillis()
        );
    }

    public static long getModuleSyncTimestamp(Context context, String moduleKey) {
        if (moduleKey == null || moduleKey.trim().isEmpty()) return 0L;
        return SharedVaultBridge.getLong(
                context,
                PUBLIC_PREFS,
                KEY_MODULE_SYNC_PREFIX + moduleKey.trim().toUpperCase(Locale.ENGLISH),
                0L
        );
    }

    public static void saveSelectedSemester(Context context, String id, String name) {
        putStr(context, PUBLIC_PREFS, KEY_SEM_ID, id);
        putStr(context, PUBLIC_PREFS, KEY_SEM_NAME, name);
    }

    public static String[] getSelectedSemester(Context context) {
        String id = getStr(context, PUBLIC_PREFS, KEY_SEM_ID, "AP2025264");
        String name = getStr(context, PUBLIC_PREFS, KEY_SEM_NAME, "Winter Semester 2025-26");
        return new String[]{ id != null ? id : "AP2025264", name != null ? name : "Winter Semester 2025-26" };
    }

    @SuppressLint("ApplySharedPref")
    public static void saveCalendarSemesterOptions(Context context, List<SemesterOption> list) {
        putStr(context, PUBLIC_PREFS, KEY_CALENDAR_SEMESTER_OPTIONS, GSON.toJson(list));
    }

    public static List<SemesterOption> getCalendarSemesterOptions(Context context) {
        String json = getStr(context, PUBLIC_PREFS, KEY_CALENDAR_SEMESTER_OPTIONS, "[]");
        try {
            List<SemesterOption> list = GSON.fromJson(json, TYPE_SEMESTER_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    @SuppressLint("ApplySharedPref")
    public static void saveAcademicCalendar(
            Context context,
            String semId,
            List<com.vtop.models.AcademicCalendarEvent> events
    ) {
        putStr(context, PUBLIC_PREFS, KEY_ACADEMIC_CALENDAR_PREFIX + semId, GSON.toJson(events));
    }

    public static List<com.vtop.models.AcademicCalendarEvent> getAcademicCalendar(
            Context context,
            String semId
    ) {
        String json = getStr(context, PUBLIC_PREFS, KEY_ACADEMIC_CALENDAR_PREFIX + semId, "[]");
        try {
            List<com.vtop.models.AcademicCalendarEvent> list =
                    GSON.fromJson(json, TYPE_CALENDAR_EVENT_LIST);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static String exportBackupJson(Context context) {
        try {
            JSONObject root = new JSONObject();
            root.put("schema", "vtop_vault_backup");
            root.put("version", 1);
            root.put("exportedAt", System.currentTimeMillis());

            JSONObject prefs = new JSONObject();
            prefs.put("APP_THEME", getStr(context, APP_PREFS, "APP_THEME", "SYSTEM"));
            prefs.put("USE_DYNAMIC_COLOR", SharedVaultBridge.getBoolean(context, APP_PREFS, "USE_DYNAMIC_COLOR", true));
            if (context.getSharedPreferences(APP_PREFS, Context.MODE_PRIVATE).contains("CUSTOM_ACCENT")) {
                prefs.put("CUSTOM_ACCENT", SharedVaultBridge.getInt(context, APP_PREFS, "CUSTOM_ACCENT", 0));
            }
            prefs.put("NAV_STYLE", getStr(context, APP_PREFS, "NAV_STYLE", "DOCK"));
            prefs.put("MERGE_LABS", SharedVaultBridge.getBoolean(context, APP_PREFS, "MERGE_LABS", true));
            prefs.put("MERGE_MARKS", SharedVaultBridge.getBoolean(context, APP_PREFS, "MERGE_MARKS", false));
            prefs.put("SHOW_OUTINGS", SharedVaultBridge.getBoolean(context, APP_PREFS, "SHOW_OUTINGS", true));
            prefs.put("SHOW_HOLIDAYS_ON_HOME", SharedVaultBridge.getBoolean(context, APP_PREFS, "SHOW_HOLIDAYS_ON_HOME", true));
            prefs.put("SHOW_GRADE_BELL_CURVE", SharedVaultBridge.getBoolean(context, APP_PREFS, "SHOW_GRADE_BELL_CURVE", true));
            prefs.put("AUTO_SYNC_INTERVAL", SharedVaultBridge.getInt(context, APP_PREFS, "AUTO_SYNC_INTERVAL", 12));
            prefs.put("PARALLEL_PORTAL_SESSION", SharedVaultBridge.getBoolean(context, APP_PREFS, "PARALLEL_PORTAL_SESSION", false));
            root.put("preferences", prefs);

            JSONObject calTemplates = new JSONObject();
            calTemplates.put("CALENDAR_TITLE", getStr(context, APP_PREFS, "CALENDAR_TITLE", "{courseCode} ({slot}) - {venue}"));
            calTemplates.put("CALENDAR_DESC", getStr(context, APP_PREFS, "CALENDAR_DESC", "Instructor: {faculty}\nType: {courseType}\nClass ID: {classId}"));
            calTemplates.put("CALENDAR_LOC", getStr(context, APP_PREFS, "CALENDAR_LOC", "{venue}"));
            root.put("calendarTemplates", calTemplates);

            String remindersJson = ReminderManager.INSTANCE.getExportJsonString(context);
            root.put("reminders", new JSONArray(remindersJson));

            return root.toString(2);
        } catch (Exception e) {
            Log.e(TAG, "Failed to export backup JSON", e);
            return null;
        }
    }

    public static boolean importBackupJson(Context context, String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return false;
        try {
            JSONObject root = new JSONObject(rawJson);
            if (!"vtop_vault_backup".equals(root.optString("schema"))) {
                return false;
            }

            JSONObject prefs = root.optJSONObject("preferences");
            if (prefs != null) {
                if (prefs.has("APP_THEME")) {
                    putStr(context, APP_PREFS, "APP_THEME", prefs.getString("APP_THEME"));
                }
                if (prefs.has("USE_DYNAMIC_COLOR")) {
                    SharedVaultBridge.putBoolean(context, APP_PREFS, "USE_DYNAMIC_COLOR", prefs.getBoolean("USE_DYNAMIC_COLOR"));
                }
                if (prefs.has("CUSTOM_ACCENT")) {
                    SharedVaultBridge.putInt(context, APP_PREFS, "CUSTOM_ACCENT", prefs.getInt("CUSTOM_ACCENT"));
                }
                if (prefs.has("NAV_STYLE")) {
                    putStr(context, APP_PREFS, "NAV_STYLE", prefs.getString("NAV_STYLE"));
                }
                if (prefs.has("MERGE_LABS")) {
                    SharedVaultBridge.putBoolean(context, APP_PREFS, "MERGE_LABS", prefs.getBoolean("MERGE_LABS"));
                }
                if (prefs.has("MERGE_MARKS")) {
                    SharedVaultBridge.putBoolean(context, APP_PREFS, "MERGE_MARKS", prefs.getBoolean("MERGE_MARKS"));
                }
                if (prefs.has("SHOW_OUTINGS")) {
                    SharedVaultBridge.putBoolean(context, APP_PREFS, "SHOW_OUTINGS", prefs.getBoolean("SHOW_OUTINGS"));
                }
                if (prefs.has("SHOW_HOLIDAYS_ON_HOME")) {
                    SharedVaultBridge.putBoolean(context, APP_PREFS, "SHOW_HOLIDAYS_ON_HOME", prefs.getBoolean("SHOW_HOLIDAYS_ON_HOME"));
                }
                if (prefs.has("SHOW_GRADE_BELL_CURVE")) {
                    SharedVaultBridge.putBoolean(context, APP_PREFS, "SHOW_GRADE_BELL_CURVE", prefs.getBoolean("SHOW_GRADE_BELL_CURVE"));
                }
                if (prefs.has("AUTO_SYNC_INTERVAL")) {
                    SharedVaultBridge.putInt(context, APP_PREFS, "AUTO_SYNC_INTERVAL", prefs.getInt("AUTO_SYNC_INTERVAL"));
                }
                if (prefs.has("PARALLEL_PORTAL_SESSION")) {
                    SharedVaultBridge.putBoolean(context, APP_PREFS, "PARALLEL_PORTAL_SESSION", prefs.getBoolean("PARALLEL_PORTAL_SESSION"));
                }
            }

            JSONObject calTemplates = root.optJSONObject("calendarTemplates");
            if (calTemplates != null) {
                if (calTemplates.has("CALENDAR_TITLE")) {
                    putStr(context, APP_PREFS, "CALENDAR_TITLE", calTemplates.getString("CALENDAR_TITLE"));
                }
                if (calTemplates.has("CALENDAR_DESC")) {
                    putStr(context, APP_PREFS, "CALENDAR_DESC", calTemplates.getString("CALENDAR_DESC"));
                }
                if (calTemplates.has("CALENDAR_LOC")) {
                    putStr(context, APP_PREFS, "CALENDAR_LOC", calTemplates.getString("CALENDAR_LOC"));
                }
            }

            JSONArray remindersArray = root.optJSONArray("reminders");
            if (remindersArray != null) {
                ReminderManager.INSTANCE.importFromJsonString(context, remindersArray.toString());
            }

            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to import backup JSON", e);
            return false;
        }
    }

    public static void clearAll(Context context) {
        if (SharedVaultBridge.useRemoteVault(context)) {
            SharedVaultBridge.call(context, "CLEAR_ALL", null, null);
        }
        context.getSharedPreferences(PUBLIC_PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        context.getSharedPreferences("vtop_fallback", Context.MODE_PRIVATE).edit().clear().apply();
        context.getSharedPreferences(SECRET_PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        AvatarManager.INSTANCE.clear(context);
        Log.d(TAG, "All local vault data AND secure credentials cleared.");
    }
}