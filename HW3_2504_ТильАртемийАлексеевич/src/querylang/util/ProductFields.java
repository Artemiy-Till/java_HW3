package querylang.util;

import querylang.db.Product;

import java.util.Comparator;

public final class ProductFields {
    private ProductFields() {
    }

    public static FieldGetter getter(String fieldName) {
        return switch (fieldName) {
            case "id" -> product -> String.valueOf(product.id());
            case "name" -> Product::name;
            case "manufacturer" -> Product::manufacturer;
            case "city" -> Product::city;
            case "quantity" -> product -> String.valueOf(product.quantity());
            default -> null;
        };
    }

    public static boolean hasField(String fieldName) {
        return getter(fieldName) != null;
    }

    public static boolean valueEquals(Product product, String fieldName, String expectedValue) {
        if ("id".equals(fieldName)) {
            Integer id = parseNumber(expectedValue);
            return id != null && product.id() == id;
        }
        if ("quantity".equals(fieldName)) {
            Integer quantity = parseNumber(expectedValue);
            return quantity != null && product.quantity() == quantity;
        }

        FieldGetter getter = getter(fieldName);
        return getter != null && getter.getFieldValue(product).equals(expectedValue);
    }

    public static Comparator<Product> comparator(String fieldName, boolean descending) {
        Comparator<Product> comparator = switch (fieldName) {
            case "id" -> Comparator.comparingInt(Product::id);
            case "quantity" -> Comparator.comparingInt(Product::quantity);
            default -> {
                FieldGetter getter = getter(fieldName);
                yield (first, second) -> {
                    String firstValue = getter.getFieldValue(first);
                    String secondValue = getter.getFieldValue(second);
                    return firstValue.compareTo(secondValue);
                };
            }
        };
        if (descending) {
            comparator = comparator.reversed();
        }
        return comparator.thenComparingInt(Product::id);
    }

    private static Integer parseNumber(String value) {
        if (value.isEmpty()) {
            return null;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return null;
            }
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException error) {
            return null;
        }
    }
}
