package poc;

import java.util.Map;

record Listing(String id, String url, String title, String location, Integer pricePln, Double areaM2,
               Map<String, String> details, boolean suggested) {
}
