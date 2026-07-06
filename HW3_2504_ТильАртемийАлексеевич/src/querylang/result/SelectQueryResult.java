package querylang.result;

import java.util.List;

public class SelectQueryResult implements QueryResult {
    private final List<List<String>> selectedValues;

    public SelectQueryResult(List<List<String>> selectedValues) {
        this.selectedValues = List.copyOf(selectedValues);
    }

    @Override
    public String message() {
        StringBuilder message = new StringBuilder();
        for (int i = 0; i < selectedValues.size(); i++) {
            if (i > 0) {
                message.append('\n');
            }
            message.append(String.join(", ", selectedValues.get(i)));
        }
        return message.toString();
    }
}
