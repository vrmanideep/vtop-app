package com.vtop.logic;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.util.LinkedHashMap;
import java.util.Map;

public class ProfileParser {

    public static Map<String, Map<String, String>> parse(String html) {
        Map<String, Map<String, String>> data = new LinkedHashMap<>();
        Map<String, String> basic = new LinkedHashMap<>();
        Map<String, String> personal = new LinkedHashMap<>();
        Map<String, String> currentAddress = new LinkedHashMap<>();
        Map<String, String> permanentAddress = new LinkedHashMap<>();
        Map<String, String> education = new LinkedHashMap<>();
        Map<String, String> family = new LinkedHashMap<>();
        Map<String, String> father = new LinkedHashMap<>();
        Map<String, String> mother = new LinkedHashMap<>();
        Map<String, String> proctor = new LinkedHashMap<>();
        Map<String, String> hostel = new LinkedHashMap<>();
        data.put("hostel", hostel);

        // Initialize defaults for existing callers
        basic.put("name", "-");
        basic.put("regno", "-");
        basic.put("vitemail", "-");
        basic.put("mobile", "-");
        basic.put("program", "-");
        basic.put("school", "-");

        data.put("basic", basic);
        data.put("personal", personal);
        data.put("current_address", currentAddress);
        data.put("permanent_address", permanentAddress);
        data.put("education", education);
        data.put("family", family);
        data.put("father", father);
        data.put("mother", mother);
        data.put("proctor", proctor);

        if (html == null || html.isEmpty()) return data;

        try {
            Document doc = Jsoup.parse(html);

            // --- 1. Top Card Student Photo (Base64) ---
            Element studentImg = doc.selectFirst(".card .row img[src^=data:]");
            if (studentImg != null) {
                String src = studentImg.attr("src").trim();
                int commaIdx = src.indexOf(',');
                if (commaIdx > 0 && commaIdx + 1 < src.length()) {
                    basic.put("photo_base64", src.substring(commaIdx + 1).trim());
                }
            }

            // --- 2. Top Card Labels ---
            Elements labels = doc.select("label");
            for (int i = 0; i < labels.size(); i++) {
                String key = labels.get(i).text().toUpperCase().trim();
                if (i + 1 < labels.size()) {
                    String val = labels.get(i + 1).text().trim();
                    if (key.contains("REGISTER NUMBER")) {
                        basic.put("regno", val);
                    } else if (key.contains("VIT EMAIL") && val.contains("@")) {
                        basic.put("vitemail", val);
                    } else if (key.contains("PROGRAM")) {
                        basic.put("program", val);
                    } else if (key.contains("SCHOOL NAME")) {
                        basic.put("school", val);
                    }
                }
            }

            // --- 3. Student Name Extraction ---
            Elements paragraphs = doc.select("p");
            for (Element p : paragraphs) {
                String style = p.attr("style");
                if (style != null && style.toLowerCase().contains("font-weight: bold")
                        && style.toLowerCase().contains("text-align: center")) {
                    basic.put("name", p.text().trim());
                    break;
                }
            }

            // --- 4. Accordion Sections Processing ---
            Elements accordionItems = doc.select(".accordion-item");
            if (!accordionItems.isEmpty()) {
                for (Element item : accordionItems) {
                    String heading = item.select(".accordion-header").text().toUpperCase().trim();
                    Element table = item.selectFirst("table");
                    if (table == null) continue;

                    if (heading.contains("PERSONAL")) {
                        parsePersonalTable(table, basic, personal, currentAddress, permanentAddress);
                    } else if (heading.contains("EDUCATIONAL")) {
                        parseEducationalTable(table, education);
                    } else if (heading.contains("FAMILY")) {
                        parseFamilyTable(table, family, father, mother);
                    } else if (heading.contains("PROCTOR")) {
                        parseProctorTable(table, proctor);
                    } else if (heading.contains("HOSTEL")) {
                        parseHostelTable(table, hostel);
                    }
                }
            } else {
                // Fallback if accordion-item wrapper is absent
                for (Element table : doc.select("table")) {
                    String fullText = table.text().toLowerCase();
                    if (fullText.contains("faculty id")) {
                        parseProctorTable(table, proctor);
                    } else if (fullText.contains("native state") || fullText.contains("blood group")) {
                        parsePersonalTable(table, basic, personal, currentAddress, permanentAddress);
                    } else if (fullText.contains("applied degree") || fullText.contains("educational qualification")) {
                        parseEducationalTable(table, education);
                    } else if (fullText.contains("father name") || fullText.contains("no.of.brothers")) {
                        parseFamilyTable(table, family, father, mother);
                    } else if (fullText.contains("block name") || fullText.contains("bed type") || fullText.contains("mess information")) {
                        parseHostelTable(table, hostel);
                    }

                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return data;
    }

    private static String normalizeLabel(String raw) {
        return raw.replaceAll("\\s+", " ").trim();
    }

    private static void parsePersonalTable(
            Element table,
            Map<String, String> basic,
            Map<String, String> personal,
            Map<String, String> currentAddress,
            Map<String, String> permanentAddress
    ) {
        Map<String, String> target = personal;
        for (Element row : table.select("tr")) {
            Elements cols = row.select("td");
            if (cols.isEmpty()) continue;

            if (cols.size() == 1 || cols.get(0).hasAttr("colspan")) {
                String banner = normalizeLabel(cols.get(0).text()).toUpperCase();
                if (banner.contains("CURRENT ADDRESS")) {
                    target = currentAddress;
                } else if (banner.contains("PERMANENT ADDRESS")) {
                    target = permanentAddress;
                }
                continue;
            }

            if (cols.size() < 2) continue;
            String k = normalizeLabel(cols.get(0).text());
            String v = normalizeLabel(cols.get(1).text());
            if (k.isEmpty()) continue;

            target.put(k, v.isEmpty() ? "-" : v);
            if (target == personal && k.toUpperCase().contains("MOBILE NUMBER") && !v.isEmpty()) {
                basic.put("mobile", v);
            }
        }
    }

    private static void parseEducationalTable(Element table, Map<String, String> education) {
        String prefix = "";
        for (Element row : table.select("tr")) {
            Elements cols = row.select("td");
            if (cols.isEmpty()) continue;

            if (cols.size() == 1 || cols.get(0).hasAttr("colspan")) {
                String banner = normalizeLabel(cols.get(0).text()).toUpperCase();
                if (banner.contains("SCHOOL") || banner.contains("COLLEGE ADDRESS")) {
                    prefix = "School ";
                }
                continue;
            }

            if (cols.size() < 2) continue;
            String k = normalizeLabel(cols.get(0).text());
            String v = normalizeLabel(cols.get(1).text());
            if (k.isEmpty()) continue;

            String finalKey = (!prefix.isEmpty() && !k.toUpperCase().startsWith("SCHOOL")
                    && !k.toUpperCase().contains("BREAK") && !k.toUpperCase().equals("REASON"))
                    ? prefix + k
                    : k;
            education.put(finalKey, v.isEmpty() ? "-" : v);
        }
    }

    private static void parseHostelTable(Element table, Map<String, String> hostel) {
        for (Element row : table.select("tr")) {
            Elements cols = row.select("td");
            if (cols.size() < 2) continue;
            String k = normalizeLabel(cols.get(0).text());
            String v = normalizeLabel(cols.get(1).text());
            if (k.isEmpty()) continue;

            // Clean up trailing dashes/parentheses in VTOP values
            String upper = k.toUpperCase();
            if (upper.contains("BLOCK") && v.contains("(")) {
                v = v.substring(0, v.indexOf('(')).trim();
            } else if (upper.contains("MESS") && v.endsWith("-")) {
                v = v.substring(0, v.length() - 1).trim();
            }
            hostel.put(k, v.isEmpty() ? "-" : v);
        }
    }

    private static void parseFamilyTable(
            Element table,
            Map<String, String> family,
            Map<String, String> father,
            Map<String, String> mother
    ) {
        Map<String, String> target = family;
        for (Element row : table.select("tr")) {
            Elements cols = row.select("td");
            if (cols.isEmpty()) continue;

            if (cols.size() == 1 || cols.get(0).hasAttr("colspan")) {
                String banner = normalizeLabel(cols.get(0).text()).toUpperCase();
                if (banner.contains("FATHER")) {
                    target = father;
                } else if (banner.contains("MOTHER")) {
                    target = mother;
                }
                continue;
            }

            if (cols.size() < 2) continue;
            String k = normalizeLabel(cols.get(0).text());
            String v = normalizeLabel(cols.get(1).text());
            if (k.isEmpty()) continue;

            if (k.toUpperCase().contains("GUARDIAN")) {
                family.put(k, v.isEmpty() ? "-" : v);
            } else {
                target.put(k, v.isEmpty() ? "-" : v);
            }
        }
    }

    private static void parseProctorTable(Element table, Map<String, String> proctor) {
        Element proctorImg = table.selectFirst("img[src^=data:]");
        if (proctorImg != null) {
            String src = proctorImg.attr("src").trim();
            int commaIdx = src.indexOf(',');
            if (commaIdx > 0 && commaIdx + 1 < src.length()) {
                proctor.put("photo_base64", src.substring(commaIdx + 1).trim());
            }
        }

        for (Element row : table.select("tr")) {
            Elements cols = row.select("td");
            if (cols.size() < 2) continue;
            String k = normalizeLabel(cols.get(0).text());
            String v = normalizeLabel(cols.get(1).text());
            if (k.isEmpty()) continue;

            proctor.put(k, v.isEmpty() ? "-" : v);

            // Keep legacy capitalized keys populated for existing callers
            String lower = k.toLowerCase();
            if (lower.contains("faculty id")) proctor.put("Faculty ID", v);
            else if (lower.contains("name")) proctor.put("Name", v);
            else if (lower.contains("email")) proctor.put("Email", v);
            else if (lower.contains("mobile")) proctor.put("Mobile", v);
            else if (lower.contains("cabin")) proctor.put("Cabin", v);
        }
    }
}