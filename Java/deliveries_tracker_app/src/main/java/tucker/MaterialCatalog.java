package tucker;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

//decides what materials the add/edit window shows and how they are grouped
//if products are found in the DB, those materials are shown with their prices
//if no products are found in the DB, default back to built in list without prices

public final class MaterialCatalog {
    //material name and price
    public record Choice(String name, String price) {}
    //free text other material
    public static final String OTHER = "Other";

    //material groups
    private static final Map<String, List<String>> GROUPS = new LinkedHashMap();
    static {
        GROUPS.put("Mulch", List.of("Brown Mulch", "Black Mulch", "Red Mulch", "Cinnamon Mulch"));
        GROUPS.put("Compost & Soil", List.of("Compost", "Garden Soil", "Top Soil", "Unprocessed Soil"));
        GROUPS.put("Sand", List.of("Sand", "Limestone Sand"));
        GROUPS.put("Limestone", List.of("#617 Limestone", "#57 Limestone"));
        GROUPS.put("River Rock", List.of("#4 River Rock", "#57 River Rock", "#8 River Rock"));
        GROUPS.put("Decorative Stone", List.of("Mojave Stone", "Canadian Blue Stone"));
    }

    private final static Map<String, List<String>> KEYWORDS = new LinkedHashMap<>();
    static{
        KEYWORDS.put("Mulch", List.of("mulch"));
        KEYWORDS.put("Compost & Soil", List.of("compost", "soil"));
        KEYWORDS.put("Sand", List.of("sand"));
        KEYWORDS.put("Limestone", List.of("limestone"));
        KEYWORDS.put("River Rock", List.of("river rock"));
        KEYWORDS.put("Decorative Stone", List.of("mojave","blue stone", "bluestone"));
    }

    private MaterialCatalog(){}

    private static String key(String name){//makes names lower case and collapses the spaces
        return name.toLowerCase().replaceAll("\\s+", " ").trim();
    }

    private static String groupFor(String key) {//group by keyword or null if none fit
        for(Map.Entry<String, List<String>> group : KEYWORDS.entrySet()){
            for (String keyword : group.getValue()){
                if(key.contains(keyword)) return group.getKey();
            }
        }
        return null;
    }

    public static Map<String,List<Choice>> build(List<Product> products) {
        Map<String, List<Choice>> result = new LinkedHashMap();

        if(products == null || products.isEmpty()){
            for (Map.Entry<String, List<String>> group : GROUPS.entrySet()){
                List<Choice> choices = new ArrayList<>();
                for (String name : group.getValue()) choices.add(new Choice(name,""));
                result.put(group.getKey(),choices);
            }
        }else {
            Map<String, Product> byName = new LinkedHashMap<>();
            for(Product p : products){
                if(!p.name().isEmpty()) byName.putIfAbsent(key(p.name()), p);
            }
            Map<String, List<Choice>> grouped = new LinkedHashMap<>();
            for(String group : GROUPS.keySet()) grouped.put(group, new ArrayList<>());
            //group the ones that match exactly
            for(Map.Entry<String, List<String>> group : GROUPS.entrySet()){
                for (String name : group.getValue()){
                    Product p = byName.remove(key(name));
                    if(p != null) grouped.get(group.getKey()).add(new Choice(p.name(), p.priceText()));
                }
            }
            //group everything else by keyword, anything still unmatched goes into more
            List<Choice> more = new ArrayList<>();
            for(Product p : byName.values()){
                Choice choice = new Choice(p.name(),p.priceText());
                String group = groupFor(key(p.name()));
                if(group != null) grouped.get(group).add(choice);
                else more.add(choice);
            }
            for(Map.Entry<String, List<Choice>> group : grouped.entrySet()){
                if(!group.getValue().isEmpty()) result.put(group.getKey(), group.getValue());
            }
            if(!more.isEmpty()) result.put("More Products", more);
        }
        result.put(OTHER, List.of(new Choice(OTHER, "")));
        return result;
    }
}   
