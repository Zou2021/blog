package com.zou.blog.service.weather;

import com.zou.blog.model.dto.IpLocationResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A resolved visitor location with a public label and private weather-provider
 * lookup candidates. The provider candidates must never be returned to a view
 * model or written to an application log because the preferred candidate can
 * contain precise coordinates.
 */
final class WeatherLocation {

    private static final BigDecimal MIN_LATITUDE = new BigDecimal("-90");
    private static final BigDecimal MAX_LATITUDE = new BigDecimal("90");
    private static final BigDecimal MIN_LONGITUDE = new BigDecimal("-180");
    private static final BigDecimal MAX_LONGITUDE = new BigDecimal("180");
    private static final Pattern DECIMAL_COORDINATE =
            Pattern.compile("[+-]?[0-9]{1,3}(?:\\.[0-9]{1,15})?");

    /** 区/县名称后缀，去掉后与心知天气的地点名比对（心知的「雁峰」对应定位的「雁峰区」）。 */
    private static final String[] DISTRICT_SUFFIXES = {"自治县", "自治旗", "新区", "林区", "特区", "区", "县", "市", "旗"};

    private final String displayCity;
    /** IP 定位到的区/县（原样，如「雁峰区」「衡山县」）；只定位到城市时为 null。 */
    private final String district;
    private final String coordinate;
    private final List<String> providerLocations;

    private WeatherLocation(String displayCity, String district, String coordinate, List<String> providerLocations) {
        this.displayCity = displayCity;
        this.district = district;
        this.coordinate = coordinate;
        this.providerLocations = Collections.unmodifiableList(providerLocations);
    }

    static WeatherLocation from(IpLocationResult result) {
        if (result == null || result.getCode() != 200) {
            return null;
        }

        String city = normalizeCity(result.getShi());
        String coordinate = normalizeCoordinatePair(result.getLat(), result.getLon());
        if (coordinate == null && city == null) {
            return null;
        }
        // 区/县只在同时知道所属城市时才用：按名字查区县要拿城市核对返回结果（各地都有「鼓楼区」「城关镇」）
        String district = city == null ? null : normalizeDistrict(result.getQu(), result.getShi(), city);

        // 顺序：坐标（心知按坐标取最近的地点，常常就是区县）→ 区县名 → 城市名
        List<String> candidates = new ArrayList<>(3);
        if (coordinate != null) {
            candidates.add(coordinate);
        }
        if (district != null) {
            candidates.add(district);
        }
        if (city != null && !city.equals(coordinate)) {
            candidates.add(city);
        }
        return new WeatherLocation(city == null ? "当前位置" : city, district, coordinate, candidates);
    }

    String getDistrict() {
        return district;
    }

    /** 这个候选是按区县名查的：结果要核对属于本市才能用。 */
    boolean isDistrictQuery(String providerLocation) {
        return district != null && district.equals(providerLocation);
    }

    /** 心知返回的地点路径（如「雁峰,衡阳,湖南,中国」）里有本市，才认为按区县名查到的是这里。 */
    boolean pathBelongsToCity(String resolvedPath) {
        if (resolvedPath == null || "当前位置".equals(displayCity)) {
            return false;
        }
        for (String part : resolvedPath.split(",")) {
            if (displayCity.equals(normalizeCity(part))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 心知解析到的地点就是定位的区县：名字与区县全称相同，或去掉「区/县/市…」后相同。
     * 「长沙县」去掉后缀和城市「长沙」同名，这种只认全称，免得把城市级结果当成县。
     */
    boolean matchesDistrict(String resolvedName) {
        if (district == null || resolvedName == null) {
            return false;
        }
        String name = resolvedName.trim();
        if (name.equals(district)) {
            return true;
        }
        String core = districtCore(district);
        return !core.equals(displayCity) && name.equals(core);
    }

    /** 访客定位标签；天气数据的覆盖范围由 WeatherService 的 sourceNote 单独说明。 */
    String displayLabel(boolean districtLevel) {
        if (!districtLevel || district == null) {
            return displayCity;
        }
        return "当前位置".equals(displayCity) ? district : displayCity + "·" + district;
    }

    private static String districtCore(String name) {
        for (String suffix : DISTRICT_SUFFIXES) {
            if (name.endsWith(suffix) && name.length() > suffix.length() + 1) {
                return name.substring(0, name.length() - suffix.length());
            }
        }
        return name;
    }

    private static String normalizeDistrict(String rawDistrict, String rawCity, String city) {
        if (rawDistrict == null) {
            return null;
        }
        String district = rawDistrict.trim();
        if (district.isEmpty() || "0".equals(district) || "unknown".equalsIgnoreCase(district)
                || "未知".equals(district) || district.length() > 16
                || district.equals(city) || district.equals(rawCity == null ? null : rawCity.trim())) {
            return null;
        }
        return district;
    }

    String getDisplayCity() {
        return displayCity;
    }

    List<String> getProviderLocations() {
        return providerLocations;
    }

    /** ERDDAP uses 0.5-degree grid cells and a longitude range of 0 to 359.5. */
    String currentMetricsGrid() {
        if (coordinate == null) {
            return null;
        }
        String[] point = coordinate.split(":", 2);
        long latitude = Math.round(Double.parseDouble(point[0]) * 2);
        long longitude = Math.floorMod(Math.round(Double.parseDouble(point[1]) * 2), 720L);
        return (latitude / 2.0) + ":" + (longitude / 2.0);
    }

    private static String normalizeCoordinatePair(String rawLatitude, String rawLongitude) {
        String latitude = normalizeCoordinate(rawLatitude, MIN_LATITUDE, MAX_LATITUDE);
        String longitude = normalizeCoordinate(rawLongitude, MIN_LONGITUDE, MAX_LONGITUDE);
        return latitude == null || longitude == null ? null : latitude + ":" + longitude;
    }

    private static String normalizeCoordinate(
            String rawValue, BigDecimal minimum, BigDecimal maximum) {
        if (rawValue == null) {
            return null;
        }
        String value = rawValue.trim();
        // Reject exponent notation before constructing a BigDecimal. A value
        // such as 1E-999999999 is numerically tiny but toPlainString() would
        // attempt an enormous allocation. The location provider emits ordinary
        // decimal coordinates, so exponent notation is never needed here.
        if (!DECIMAL_COORDINATE.matcher(value).matches()) {
            return null;
        }
        try {
            BigDecimal coordinate = new BigDecimal(value);
            if (coordinate.compareTo(minimum) < 0 || coordinate.compareTo(maximum) > 0) {
                return null;
            }
            BigDecimal normalized = coordinate.stripTrailingZeros();
            return normalized.signum() == 0 ? "0" : normalized.toPlainString();
        } catch (NumberFormatException invalidCoordinate) {
            return null;
        }
    }

    private static String normalizeCity(String rawCity) {
        if (rawCity == null) {
            return null;
        }
        String city = rawCity.trim();
        if (city.isEmpty() || "0".equals(city) || "unknown".equalsIgnoreCase(city)
                || "未知".equals(city)) {
            return null;
        }
        String[] suffixes = {"特别行政区", "自治州", "地区", "市", "盟"};
        for (String suffix : suffixes) {
            if (city.endsWith(suffix) && city.length() > suffix.length()) {
                city = city.substring(0, city.length() - suffix.length()).trim();
                break;
            }
        }
        return city.isEmpty() ? null : city;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof WeatherLocation)) {
            return false;
        }
        WeatherLocation that = (WeatherLocation) other;
        return displayCity.equals(that.displayCity)
                && Objects.equals(district, that.district)
                && providerLocations.equals(that.providerLocations);
    }

    @Override
    public int hashCode() {
        return Objects.hash(displayCity, district, providerLocations);
    }
}
