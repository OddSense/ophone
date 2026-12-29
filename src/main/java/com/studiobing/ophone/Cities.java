package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The cities that the world clock knows, by letter. */
final class Cities {
    record City(String name, String country, ZoneId zone) {
        /** What it's found by, without accents. */
        boolean has(String words) {
            String all = plain(name + " " + country);
            for (String word : plain(words).strip().split("\\s+")) if (!all.startsWith(word) && !all.contains(" " + word)) return false;
            return true;
        }
    }

    private static final String ALL = """
        Abu Dhabi|United Arab Emirates|Asia/Dubai
        Accra|Ghana|Africa/Accra
        Addis Ababa|Ethiopia|Africa/Addis_Ababa
        Adelaide|Australia|Australia/Adelaide
        Algiers|Algeria|Africa/Algiers
        Almaty|Kazakhstan|Asia/Almaty
        Amman|Jordan|Asia/Amman
        Amsterdam|Netherlands|Europe/Amsterdam
        Anchorage|U.S.A.|America/Anchorage
        Ankara|Türkiye|Europe/Istanbul
        Athens|Greece|Europe/Athens
        Atlanta|U.S.A.|America/New_York
        Auckland|New Zealand|Pacific/Auckland
        Austin|U.S.A.|America/Chicago
        Baghdad|Iraq|Asia/Baghdad
        Baku|Azerbaijan|Asia/Baku
        Bangkok|Thailand|Asia/Bangkok
        Barcelona|Spain|Europe/Madrid
        Beijing|China|Asia/Shanghai
        Beirut|Lebanon|Asia/Beirut
        Belgrade|Serbia|Europe/Belgrade
        Bengaluru|India|Asia/Kolkata
        Berlin|Germany|Europe/Berlin
        Bogotá|Colombia|America/Bogota
        Boston|U.S.A.|America/New_York
        Brasília|Brazil|America/Sao_Paulo
        Brisbane|Australia|Australia/Brisbane
        Brussels|Belgium|Europe/Brussels
        Bucharest|Romania|Europe/Bucharest
        Budapest|Hungary|Europe/Budapest
        Buenos Aires|Argentina|America/Argentina/Buenos_Aires
        Cairo|Egypt|Africa/Cairo
        Calgary|Canada|America/Edmonton
        Cape Town|South Africa|Africa/Johannesburg
        Caracas|Venezuela|America/Caracas
        Casablanca|Morocco|Africa/Casablanca
        Chicago|U.S.A.|America/Chicago
        Colombo|Sri Lanka|Asia/Colombo
        Copenhagen|Denmark|Europe/Copenhagen
        Cupertino|U.S.A.|America/Los_Angeles
        Dakar|Senegal|Africa/Dakar
        Dallas|U.S.A.|America/Chicago
        Delhi|India|Asia/Kolkata
        Denver|U.S.A.|America/Denver
        Detroit|U.S.A.|America/Detroit
        Dhaka|Bangladesh|Asia/Dhaka
        Doha|Qatar|Asia/Qatar
        Dubai|United Arab Emirates|Asia/Dubai
        Dublin|Ireland|Europe/Dublin
        Edinburgh|Scotland|Europe/London
        Frankfurt|Germany|Europe/Berlin
        Geneva|Switzerland|Europe/Zurich
        Guatemala City|Guatemala|America/Guatemala
        Halifax|Canada|America/Halifax
        Hamburg|Germany|Europe/Berlin
        Hanoi|Vietnam|Asia/Ho_Chi_Minh
        Harare|Zimbabwe|Africa/Harare
        Havana|Cuba|America/Havana
        Helsinki|Finland|Europe/Helsinki
        Ho Chi Minh City|Vietnam|Asia/Ho_Chi_Minh
        Hong Kong|China|Asia/Hong_Kong
        Honolulu|U.S.A.|Pacific/Honolulu
        Houston|U.S.A.|America/Chicago
        Islamabad|Pakistan|Asia/Karachi
        Istanbul|Türkiye|Europe/Istanbul
        Jakarta|Indonesia|Asia/Jakarta
        Jerusalem|Israel|Asia/Jerusalem
        Johannesburg|South Africa|Africa/Johannesburg
        Kabul|Afghanistan|Asia/Kabul
        Karachi|Pakistan|Asia/Karachi
        Kathmandu|Nepal|Asia/Kathmandu
        Kinshasa|Congo|Africa/Kinshasa
        Kolkata|India|Asia/Kolkata
        Kuala Lumpur|Malaysia|Asia/Kuala_Lumpur
        Kuwait City|Kuwait|Asia/Kuwait
        Kyiv|Ukraine|Europe/Kiev
        La Paz|Bolivia|America/La_Paz
        Lagos|Nigeria|Africa/Lagos
        Las Vegas|U.S.A.|America/Los_Angeles
        Lima|Peru|America/Lima
        Lisbon|Portugal|Europe/Lisbon
        London|United Kingdom|Europe/London
        Los Angeles|U.S.A.|America/Los_Angeles
        Madrid|Spain|Europe/Madrid
        Manila|Philippines|Asia/Manila
        Mecca|Saudi Arabia|Asia/Riyadh
        Melbourne|Australia|Australia/Melbourne
        Mexico City|Mexico|America/Mexico_City
        Miami|U.S.A.|America/New_York
        Milan|Italy|Europe/Rome
        Minneapolis|U.S.A.|America/Chicago
        Montevideo|Uruguay|America/Montevideo
        Montreal|Canada|America/Toronto
        Moscow|Russia|Europe/Moscow
        Mumbai|India|Asia/Kolkata
        Munich|Germany|Europe/Berlin
        Nairobi|Kenya|Africa/Nairobi
        New Orleans|U.S.A.|America/Chicago
        New York|U.S.A.|America/New_York
        Nuuk|Greenland|America/Godthab
        Oslo|Norway|Europe/Oslo
        Ottawa|Canada|America/Toronto
        Panama City|Panama|America/Panama
        Paris|France|Europe/Paris
        Perth|Australia|Australia/Perth
        Philadelphia|U.S.A.|America/New_York
        Phoenix|U.S.A.|America/Phoenix
        Portland|U.S.A.|America/Los_Angeles
        Prague|Czechia|Europe/Prague
        Quito|Ecuador|America/Guayaquil
        Reykjavík|Iceland|Atlantic/Reykjavik
        Riga|Latvia|Europe/Riga
        Rio de Janeiro|Brazil|America/Sao_Paulo
        Riyadh|Saudi Arabia|Asia/Riyadh
        Rome|Italy|Europe/Rome
        Salt Lake City|U.S.A.|America/Denver
        San Diego|U.S.A.|America/Los_Angeles
        San Francisco|U.S.A.|America/Los_Angeles
        San José|Costa Rica|America/Costa_Rica
        San Juan|Puerto Rico|America/Puerto_Rico
        Santiago|Chile|America/Santiago
        Santo Domingo|Dominican Republic|America/Santo_Domingo
        São Paulo|Brazil|America/Sao_Paulo
        Seattle|U.S.A.|America/Los_Angeles
        Seoul|South Korea|Asia/Seoul
        Shanghai|China|Asia/Shanghai
        Singapore|Singapore|Asia/Singapore
        Sofia|Bulgaria|Europe/Sofia
        St. John's|Canada|America/St_Johns
        Stockholm|Sweden|Europe/Stockholm
        Suva|Fiji|Pacific/Fiji
        Sydney|Australia|Australia/Sydney
        Taipei|Taiwan|Asia/Taipei
        Tallinn|Estonia|Europe/Tallinn
        Tashkent|Uzbekistan|Asia/Tashkent
        Tehran|Iran|Asia/Tehran
        Tokyo|Japan|Asia/Tokyo
        Toronto|Canada|America/Toronto
        Tunis|Tunisia|Africa/Tunis
        Ulaanbaatar|Mongolia|Asia/Ulaanbaatar
        Vancouver|Canada|America/Vancouver
        Vienna|Austria|Europe/Vienna
        Vilnius|Lithuania|Europe/Vilnius
        Warsaw|Poland|Europe/Warsaw
        Washington, D.C.|U.S.A.|America/New_York
        Winnipeg|Canada|America/Winnipeg
        Yangon|Myanmar|Asia/Yangon
        Zagreb|Croatia|Europe/Zagreb
        Zürich|Switzerland|Europe/Zurich
        """;

    private static final List<City> LIST = read();

    private Cities() {
    }

    private static List<City> read() {
        List<City> all = new ArrayList<>();
        for (String line : ALL.lines().toList()) {
            String[] parts = line.split("\\|");
            try {
                all.add(new City(parts[0], parts[1], ZoneId.of(parts[2])));
            } catch (DateTimeException e) {
                OPhone.LOG.warn("This Java doesn't know the time in {}", parts[0]);
            }
        }
        return List.copyOf(all);
    }

    static List<City> all() {
        return LIST;
    }

    static @Nullable City of(String name) {
        for (City city : LIST) if (city.name.equals(name)) return city;
        return null;
    }

    static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    static char letter(City city) {
        return Character.toUpperCase(plain(city.name).charAt(0));
    }
}
