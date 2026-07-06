package querylang.parsing;

import querylang.db.Product;
import querylang.queries.ClearQuery;
import querylang.queries.InsertQuery;
import querylang.queries.Query;
import querylang.queries.RemoveQuery;
import querylang.queries.SelectQuery;
import querylang.util.FieldGetter;
import querylang.util.ProductFields;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

public class QueryParser {

    public ParsingResult<Query> parse(String line) {
        if (line == null) {
            return ParsingResult.error("Empty query");
        }

        line = line.strip();

        if (line.isEmpty()) {
            return ParsingResult.error("Empty query");
        }

        String[] parts = line.split("\\s+", 2);

        String queryName = parts[0].strip();
        queryName = queryName.toUpperCase();

        String arguments = "";

        if (parts.length > 1) {
            arguments = parts[1].strip();
        }

        if (queryName.equals("CLEAR")) {
            return parseClear(arguments);
        }

        if (queryName.equals("SELECT")) {
            return parseSelect(arguments);
        }

        if (queryName.equals("INSERT")) {
            return parseInsert(arguments);
        }

        if (queryName.equals("REMOVE")) {
            return parseRemove(arguments);
        }

        return ParsingResult.error("Unexpected query name '" + queryName + "'");
    }

    private ParsingResult<Query> parseClear(String arguments) {
        if (!arguments.isEmpty()) {
            return ParsingResult.error("'CLEAR' doesn't accept arguments");
        }

        ClearQuery query = new ClearQuery();
        return ParsingResult.of(query);
    }

    private ParsingResult<Query> parseSelect(String arguments) {
        SelectedFields selectedFields = parseSelectedFields(arguments);

        if (selectedFields == null) {
            return ParsingResult.error("Invalid SELECT arguments");
        }

        List<Filter> filters = new ArrayList<Filter>();

        Comparator<Product> comparator = new Comparator<Product>() {
            public int compare(Product first, Product second) {
                return first.id() - second.id();
            }
        };

        boolean hasOrder = false;

        String rest = selectedFields.rest;
        rest = rest.strip();

        while (!rest.isEmpty()) {
            ParsedPart part = parseNextPart(rest);

            if (part == null) {
                return ParsingResult.error("Invalid SELECT subquery");
            }

            if (part.name.equalsIgnoreCase("FILTER")) {
                Filter filter = parseFilter(part.arguments);

                if (filter == null) {
                    return ParsingResult.error("Invalid FILTER arguments");
                }

                filters.add(filter);
            } else {
                if (part.name.equalsIgnoreCase("ORDER")) {
                    if (hasOrder) {
                        return ParsingResult.error("ORDER can be used only once");
                    }

                    Comparator<Product> parsedComparator = parseOrder(part.arguments);

                    if (parsedComparator == null) {
                        return ParsingResult.error("Invalid ORDER arguments");
                    }

                    comparator = parsedComparator;
                    hasOrder = true;
                } else {
                    return ParsingResult.error("Unexpected SELECT subquery '" + part.name + "'");
                }
            }

            rest = part.rest;
            rest = rest.strip();
        }

        Predicate<Product> predicate = new Predicate<Product>() {
            public boolean test(Product product) {
                for (int i = 0; i < filters.size(); i++) {
                    Filter filter = filters.get(i);

                    boolean ok = ProductFields.valueEquals(product, filter.fieldName, filter.value);

                    if (!ok) {
                        return false;
                    }
                }

                return true;
            }
        };

        SelectQuery query = new SelectQuery(selectedFields.getters, predicate, comparator);
        return ParsingResult.of(query);
    }

    private ParsingResult<Query> parseInsert(String arguments) {
        if (!arguments.startsWith("(")) {
            return ParsingResult.error("Invalid INSERT arguments");
        }

        if (!arguments.endsWith(")")) {
            return ParsingResult.error("Invalid INSERT arguments");
        }

        String textInside = arguments.substring(1, arguments.length() - 1);

        List<String> values = splitArguments(textInside);

        if (values == null) {
            return ParsingResult.error("INSERT requires 4 arguments");
        }

        if (values.size() != 4) {
            return ParsingResult.error("INSERT requires 4 arguments");
        }

        String name = values.get(0).trim();
        String manufacturer = values.get(1).trim();
        String city = values.get(2).trim();
        String quantityText = values.get(3);

        if (name.isEmpty()) {
            return ParsingResult.error("Product fields must not be empty");
        }

        if (manufacturer.isEmpty()) {
            return ParsingResult.error("Product fields must not be empty");
        }

        if (city.isEmpty()) {
            return ParsingResult.error("Product fields must not be empty");
        }

        Integer quantity = parseNonNegativeNumber(quantityText);

        if (quantity == null) {
            return ParsingResult.error("Quantity must be a non-negative integer");
        }

        Product product = new Product(0, name, manufacturer, city, quantity);
        InsertQuery query = new InsertQuery(product);

        return ParsingResult.of(query);
    }

    private ParsingResult<Query> parseRemove(String arguments) {
        Integer id = parseNonNegativeNumber(arguments);

        if (id == null) {
            return ParsingResult.error("Invalid product id");
        }

        RemoveQuery query = new RemoveQuery(id);
        return ParsingResult.of(query);
    }

    private SelectedFields parseSelectedFields(String arguments) {
        if (arguments.equals("*")) {
            List<String> fields = getAllFields();
            List<FieldGetter> getters = gettersByNames(fields);

            return new SelectedFields(getters, "");
        }

        if (arguments.startsWith("* ")) {
            List<String> fields = getAllFields();
            List<FieldGetter> getters = gettersByNames(fields);

            String rest = arguments.substring(1);
            return new SelectedFields(getters, rest);
        }

        if (!arguments.startsWith("(")) {
            return null;
        }

        int closingIndex = arguments.indexOf(')');

        if (closingIndex < 0) {
            return null;
        }

        String fieldsText = arguments.substring(1, closingIndex);

        List<String> fieldNames = splitArguments(fieldsText);

        if (fieldNames == null) {
            return null;
        }

        if (fieldNames.isEmpty()) {
            return null;
        }

        List<FieldGetter> getters = gettersByNames(fieldNames);

        if (getters == null) {
            return null;
        }

        String rest = arguments.substring(closingIndex + 1);

        if (!rest.isEmpty()) {
            char firstChar = rest.charAt(0);

            if (!Character.isWhitespace(firstChar)) {
                return null;
            }
        }

        return new SelectedFields(getters, rest);
    }

    private List<String> getAllFields() {
        List<String> fields = new ArrayList<String>();

        fields.add("id");
        fields.add("name");
        fields.add("manufacturer");
        fields.add("city");
        fields.add("quantity");

        return fields;
    }

    private List<FieldGetter> gettersByNames(List<String> fieldNames) {
        List<FieldGetter> getters = new ArrayList<FieldGetter>();

        for (int i = 0; i < fieldNames.size(); i++) {
            String fieldName = fieldNames.get(i);

            String trimmed = fieldName.trim();

            if (!fieldName.equals(trimmed)) {
                return null;
            }

            if (!ProductFields.hasField(fieldName)) {
                return null;
            }

            FieldGetter getter = ProductFields.getter(fieldName);
            getters.add(getter);
        }

        return getters;
    }

    private ParsedPart parseNextPart(String text) {
        int openingIndex = text.indexOf('(');

        if (openingIndex <= 0) {
            return null;
        }

        String name = text.substring(0, openingIndex);

        if (name.isBlank()) {
            return null;
        }

        String trimmedName = name.trim();

        if (!name.equals(trimmedName)) {
            return null;
        }

        int closingIndex = findSubqueryClosingParenthesis(text, openingIndex + 1);

        if (closingIndex < 0) {
            return null;
        }

        String arguments = text.substring(openingIndex + 1, closingIndex);
        String rest = text.substring(closingIndex + 1);

        if (!rest.isEmpty()) {
            char firstChar = rest.charAt(0);

            if (!Character.isWhitespace(firstChar)) {
                return null;
            }
        }

        return new ParsedPart(name, arguments, rest);
    }

    private Filter parseFilter(String arguments) {
        List<String> values = splitArguments(arguments);

        if (values == null) {
            return null;
        }

        if (values.size() != 2) {
            return null;
        }

        String fieldName = values.get(0);
        String value = values.get(1);

        String trimmedFieldName = fieldName.trim();

        if (!fieldName.equals(trimmedFieldName)) {
            return null;
        }

        if (!ProductFields.hasField(fieldName)) {
            return null;
        }

        if (value.isEmpty()) {
            return null;
        }

        String trimmedValue = value.trim();

        if (!value.equals(trimmedValue)) {
            return null;
        }

        if (isNumericField(fieldName) && parseNonNegativeNumber(value) == null) {
            return null;
        }

        return new Filter(fieldName, value);
    }

    private Comparator<Product> parseOrder(String arguments) {
        List<String> values = splitArguments(arguments);

        if (values == null) {
            return null;
        }

        if (values.size() != 2) {
            return null;
        }

        String fieldName = values.get(0);
        String direction = values.get(1);

        String trimmedFieldName = fieldName.trim();

        if (!fieldName.equals(trimmedFieldName)) {
            return null;
        }

        if (!ProductFields.hasField(fieldName)) {
            return null;
        }

        if (!direction.equals(direction.trim())) {
            return null;
        }

        if (direction.equals("ASC")) {
            return ProductFields.comparator(fieldName, false);
        }

        if (direction.equals("DESC")) {
            return ProductFields.comparator(fieldName, true);
        }

        return null;
    }

    private List<String> splitArguments(String text) {
        List<String> arguments = new ArrayList<String>();

        int start = 0;

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (currentChar == ',') {
                String argument = text.substring(start, i);
                arguments.add(argument);

                start = i + 1;

                if (start >= text.length()) {
                    return null;
                }

                char nextChar = text.charAt(start);

                if (!Character.isWhitespace(nextChar)) {
                    return null;
                }

                while (start < text.length()) {
                    char spaceChar = text.charAt(start);

                    if (Character.isWhitespace(spaceChar)) {
                        start++;
                    } else {
                        break;
                    }
                }
            }
        }

        String lastArgument = text.substring(start);
        arguments.add(lastArgument);

        return arguments;
    }

    private Integer parseNonNegativeNumber(String text) {
        if (text.isEmpty()) {
            return null;
        }

        for (int i = 0; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (!Character.isDigit(currentChar)) {
                return null;
            }
        }

        try {
            Integer number = Integer.parseInt(text);
            return number;
        } catch (NumberFormatException error) {
            return null;
        }
    }

    private int findSubqueryClosingParenthesis(String text, int start) {
        for (int i = start; i < text.length(); i++) {
            char currentChar = text.charAt(i);

            if (currentChar == ')') {
                boolean isLastChar = i == text.length() - 1;

                if (isLastChar || Character.isWhitespace(text.charAt(i + 1))) {
                    return i;
                }
            }
        }

        return -1;
    }

    private boolean isNumericField(String fieldName) {
        return fieldName.equals("id") || fieldName.equals("quantity");
    }

    private static class SelectedFields {
        private final List<FieldGetter> getters;
        private final String rest;

        public SelectedFields(List<FieldGetter> getters, String rest) {
            this.getters = getters;
            this.rest = rest;
        }
    }

    private static class ParsedPart {
        private final String name;
        private final String arguments;
        private final String rest;

        public ParsedPart(String name, String arguments, String rest) {
            this.name = name;
            this.arguments = arguments;
            this.rest = rest;
        }
    }

    private static class Filter {
        private final String fieldName;
        private final String value;

        public Filter(String fieldName, String value) {
            this.fieldName = fieldName;
            this.value = value;
        }
    }
}
