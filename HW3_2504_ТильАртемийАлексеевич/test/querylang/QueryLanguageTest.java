package querylang;

import org.junit.jupiter.api.Test;
import querylang.db.Database;
import querylang.db.Product;
import querylang.parsing.ParsingResult;
import querylang.parsing.QueryParser;
import querylang.queries.Query;
import querylang.util.FieldGetter;
import querylang.util.ProductFields;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class QueryLanguageTest {
    @Test
    public void insertCorrectProductReturnsNewId() {
        assertEquals("Product with id 0 was added successfully", execute("INSERT (Guitar, Yamaha, Tokyo, 12)"));
    }

    @Test
    public void insertTrimsTextFields() {
        Database database = new Database();
        execute(database, "INSERT (  Guitar  , Yamaha, Tokyo, 12)");

        assertEquals("Guitar", database.getAll().get(0).name());
    }

    @Test
    public void insertWithBadQuantityReturnsParsingError() {
        ParsingResult<Query> result = new QueryParser().parse("INSERT (Guitar, Yamaha, Tokyo, -1)");

        assertTrue(result.isError());
    }

    @Test
    public void selectAllReturnsAllFields() {
        Database database = filledDatabase();

        String message = execute(database, "SELECT *");

        assertEquals("""
                0, Guitar, Yamaha, Tokyo, 12
                1, Pie, Bakery, Moscow, 12
                2, Tea, Hot Shop, Vladimir, 0""", message);
    }

    @Test
    public void selectConcreteFieldsReturnsOnlyThem() {
        Database database = filledDatabase();

        String message = execute(database, "SELECT (quantity, name, quantity, id)");

        assertEquals("""
                12, Guitar, 12, 0
                12, Pie, 12, 1
                0, Tea, 0, 2""", message);
    }

    @Test
    public void selectWithFilterReturnsMatchingRows() {
        Database database = filledDatabase();

        String message = execute(database, "SELECT (id) FILTER(city, Moscow)");

        assertEquals("1", message);
    }

    @Test
    public void selectWithSeveralFiltersReturnsCommonRows() {
        Database database = filledDatabase();

        String message = execute(database, "SELECT (id) FILTER(quantity, 12) FILTER(city, Tokyo)");

        assertEquals("0", message);
    }

    @Test
    public void selectFilterSupportsClosingParenthesisInsideTextValue() {
        Database database = new Database();
        execute(database, "INSERT (A)B, Factory, Moscow, 1)");

        String message = execute(database, "SELECT (name) FILTER(name, A)B)");

        assertEquals("A)B", message);
    }

    @Test
    public void parserAcceptsWhitespaceAfterComma() {
        Database database = filledDatabase();

        String message = execute(database, "SELECT (id) FILTER(city,\tMoscow)");

        assertEquals("1", message);
    }

    @Test
    public void selectWithOrderAscSortsRows() {
        Database database = filledDatabase();

        String message = execute(database, "SELECT (id) ORDER(city, ASC)");

        assertEquals("""
                1
                0
                2""", message);
    }

    @Test
    public void selectWithOrderDescSortsRows() {
        Database database = filledDatabase();

        String message = execute(database, "SELECT (id) ORDER(city, DESC)");

        assertEquals("""
                2
                0
                1""", message);
    }

    @Test
    public void selectWithOrderByQuantitySortsNumerically() {
        Database database = new Database();
        execute(database, "INSERT (Small, Factory, Moscow, 2)");
        execute(database, "INSERT (Medium, Factory, Moscow, 10)");
        execute(database, "INSERT (Large, Factory, Moscow, 100)");

        String message = execute(database, "SELECT (quantity) ORDER(quantity, ASC)");

        assertEquals("""
                2
                10
                100""", message);
    }

    @Test
    public void selectWithUnknownFieldReturnsParsingError() {
        ParsingResult<Query> result = new QueryParser().parse("SELECT (price)");

        assertTrue(result.isError());
    }

    @Test
    public void removeExistingProductReturnsSuccess() {
        Database database = filledDatabase();

        String message = execute(database, "REMOVE 1");

        assertEquals("Product with id 1 was removed successfully", message);
    }

    @Test
    public void removeMissingProductReturnsNotFound() {
        Database database = filledDatabase();

        String message = execute(database, "REMOVE 7");

        assertEquals("Product with id 7 not found", message);
    }

    @Test
    public void clearReturnsNumberOfRemovedProducts() {
        Database database = filledDatabase();

        String message = execute(database, "CLEAR");

        assertEquals("3 products were removed successfully", message);
    }

    @Test
    public void filterWithoutSpaceAfterCommaReturnsParsingError() {
        ParsingResult<Query> result = new QueryParser().parse("SELECT * FILTER(city,Moscow)");

        assertTrue(result.isError());
    }

    @Test
    public void orderWithWrongDirectionCaseReturnsParsingError() {
        ParsingResult<Query> result = new QueryParser().parse("SELECT * ORDER(city, Asc)");

        assertTrue(result.isError());
    }

    @Test
    public void parserRejectsInvalidTopLevelQueries() {
        assertParsingError(null, "Empty query");
        assertParsingError("   ", "Empty query");
        assertParsingError("UPDATE (Tea)", "Unexpected query name 'UPDATE'");
        assertParsingError("CLEAR now", "'CLEAR' doesn't accept arguments");
    }

    @Test
    public void parserRejectsInvalidInsertQueries() {
        assertParsingError("INSERT Guitar, Yamaha, Tokyo, 12)", "Invalid INSERT arguments");
        assertParsingError("INSERT (Guitar, Yamaha, Tokyo, 12", "Invalid INSERT arguments");
        assertParsingError("INSERT (Guitar, Yamaha, Tokyo,)", "INSERT requires 4 arguments");
        assertParsingError("INSERT (Guitar, Yamaha, Tokyo)", "INSERT requires 4 arguments");
        assertParsingError("INSERT (, Yamaha, Tokyo, 12)", "Product fields must not be empty");
        assertParsingError("INSERT (Guitar, , Tokyo, 12)", "Product fields must not be empty");
        assertParsingError("INSERT (Guitar, Yamaha, , 12)", "Product fields must not be empty");
        assertParsingError("INSERT (Guitar, Yamaha, Tokyo, ten)", "Quantity must be a non-negative integer");
        assertParsingError("INSERT (Guitar, Yamaha, Tokyo, 999999999999999999999)", "Quantity must be a non-negative integer");
    }

    @Test
    public void parserRejectsInvalidRemoveQueries() {
        assertParsingError("REMOVE", "Invalid product id");
        assertParsingError("REMOVE 1a", "Invalid product id");
        assertParsingError("REMOVE 999999999999999999999", "Invalid product id");
    }

    @Test
    public void parserRejectsInvalidSelectFieldLists() {
        assertParsingError("SELECT id", "Invalid SELECT arguments");
        assertParsingError("SELECT (id", "Invalid SELECT arguments");
        assertParsingError("SELECT ()", "Invalid SELECT arguments");
        assertParsingError("SELECT (id )", "Invalid SELECT arguments");
        assertParsingError("SELECT (unknown)", "Invalid SELECT arguments");
        assertParsingError("SELECT (id)FILTER(city, Moscow)", "Invalid SELECT arguments");
    }

    @Test
    public void parserRejectsInvalidSelectSubqueries() {
        assertParsingError("SELECT * (city, Moscow)", "Invalid SELECT subquery");
        assertParsingError("SELECT *  (city, Moscow)", "Invalid SELECT subquery");
        assertParsingError("SELECT * FILTER (city, Moscow)", "Invalid SELECT subquery");
        assertParsingError("SELECT * FILTER(city, Moscow", "Invalid SELECT subquery");
        assertParsingError("SELECT * FILTER(city, Moscow)ORDER(city, ASC)", "Invalid SELECT subquery");
        assertParsingError("SELECT * GROUP(city)", "Unexpected SELECT subquery 'GROUP'");
    }

    @Test
    public void parserRejectsInvalidFilters() {
        assertParsingError("SELECT * FILTER(city,)", "Invalid FILTER arguments");
        assertParsingError("SELECT * FILTER(city)", "Invalid FILTER arguments");
        assertParsingError("SELECT * FILTER( city, Moscow)", "Invalid FILTER arguments");
        assertParsingError("SELECT * FILTER(price, 12)", "Invalid FILTER arguments");
    }

    @Test
    public void parserRejectsInvalidOrders() {
        assertParsingError("SELECT * ORDER(city,)", "Invalid ORDER arguments");
        assertParsingError("SELECT * ORDER(city)", "Invalid ORDER arguments");
        assertParsingError("SELECT * ORDER( city, ASC)", "Invalid ORDER arguments");
        assertParsingError("SELECT * ORDER(price, ASC)", "Invalid ORDER arguments");
        assertParsingError("SELECT * ORDER(city, UP)", "Invalid ORDER arguments");
        assertParsingError("SELECT * ORDER(city, ASC) ORDER(id, DESC)", "ORDER can be used only once");
    }

    @Test
    public void parserRejectsFiltersWithInvalidValues() {
        assertParsingError("SELECT * FILTER(city, Moscow )", "Invalid FILTER arguments");
        assertParsingError("SELECT * FILTER(city, )", "Invalid FILTER arguments");
        assertParsingError("SELECT * FILTER(quantity, many)", "Invalid FILTER arguments");
    }

    @Test
    public void parsingResultCoversSuccessErrorAndMapBranches() {
        ParsingResult<Integer> present = ParsingResult.of(7);
        ParsingResult<String> mappedPresent = present.map(value -> "value=" + value);
        ParsingResult<Integer> error = ParsingResult.error("bad");
        ParsingResult<String> mappedError = error.map(value -> "unused");

        assertTrue(present.isPresent());
        assertFalse(present.isError());
        assertEquals(7, present.getValue());
        assertEquals("value=7", mappedPresent.getValue());
        assertTrue(error.isError());
        assertFalse(error.isPresent());
        assertEquals("bad", error.getErrorMessage());
        assertTrue(mappedError.isError());
        assertEquals("bad", mappedError.getErrorMessage());
        assertThrows(NullPointerException.class, () -> ParsingResult.of(null));
        assertThrows(NullPointerException.class, () -> ParsingResult.error(null));
        assertThrows(NullPointerException.class, present::getErrorMessage);
        assertThrows(NullPointerException.class, error::getValue);
    }

    @Test
    public void productAccessorsEqualsHashCodeAndToStringWork() {
        Product product = new Product(1, "Tea", "Hot Shop", "Vladimir", 3);
        Product same = new Product(1, "Tea", "Hot Shop", "Vladimir", 3);

        assertEquals(1, product.id());
        assertEquals("Tea", product.name());
        assertEquals("Hot Shop", product.manufacturer());
        assertEquals("Vladimir", product.city());
        assertEquals(3, product.quantity());
        assertEquals(product, product);
        assertEquals(product, same);
        assertEquals(product.hashCode(), same.hashCode());
        assertEquals("Product[id=1, name=Tea, manufacturer=Hot Shop, city=Vladimir, quantity=3]", product.toString());
        assertNotEquals(product, null);
        assertNotEquals(product, "Tea");
        assertNotEquals(product, new Product(2, "Tea", "Hot Shop", "Vladimir", 3));
        assertNotEquals(product, new Product(1, "Pie", "Hot Shop", "Vladimir", 3));
        assertNotEquals(product, new Product(1, "Tea", "Bakery", "Vladimir", 3));
        assertNotEquals(product, new Product(1, "Tea", "Hot Shop", "Moscow", 3));
        assertNotEquals(product, new Product(1, "Tea", "Hot Shop", "Vladimir", 4));
    }

    @Test
    public void databaseReturnsCopyAndUpdatesSize() {
        Database database = new Database();
        Product product = new Product(100, "Tea", "Hot Shop", "Vladimir", 3);

        assertEquals(0, database.size());
        assertEquals(0, database.add(product));
        assertEquals(1, database.size());
        assertEquals(new Product(0, "Tea", "Hot Shop", "Vladimir", 3), database.getAll().get(0));
        assertThrows(UnsupportedOperationException.class, () -> database.getAll().add(product));
        database.clear();
        assertEquals(0, database.size());
    }

    @Test
    public void productFieldsReturnGettersAndCompareValues() {
        Product first = new Product(1, "Tea", "Hot Shop", "Vladimir", 10);
        Product second = new Product(2, "Pie", "Bakery", "Moscow", 2);

        assertFieldValue("1", "id", first);
        assertFieldValue("Tea", "name", first);
        assertFieldValue("Hot Shop", "manufacturer", first);
        assertFieldValue("Vladimir", "city", first);
        assertFieldValue("10", "quantity", first);
        assertNull(ProductFields.getter("price"));
        assertFalse(ProductFields.hasField("price"));
        assertTrue(ProductFields.valueEquals(first, "id", "1"));
        assertFalse(ProductFields.valueEquals(first, "id", ""));
        assertFalse(ProductFields.valueEquals(first, "id", "x"));
        assertFalse(ProductFields.valueEquals(first, "id", "999999999999999999999"));
        assertTrue(ProductFields.valueEquals(first, "quantity", "10"));
        assertFalse(ProductFields.valueEquals(first, "quantity", "x"));
        assertTrue(ProductFields.valueEquals(first, "name", "Tea"));
        assertFalse(ProductFields.valueEquals(first, "name", "Pie"));
        assertFalse(ProductFields.valueEquals(first, "price", "10"));

        Comparator<Product> ascendingByName = ProductFields.comparator("name", false);
        Comparator<Product> descendingByName = ProductFields.comparator("name", true);
        Comparator<Product> ascendingByQuantity = ProductFields.comparator("quantity", false);
        Comparator<Product> descendingByQuantity = ProductFields.comparator("quantity", true);
        Comparator<Product> descendingById = ProductFields.comparator("id", true);
        assertTrue(ascendingByName.compare(first, second) > 0);
        assertTrue(descendingByName.compare(first, second) < 0);
        assertTrue(ascendingByQuantity.compare(first, second) > 0);
        assertTrue(descendingByQuantity.compare(first, second) < 0);
        assertTrue(descendingById.compare(first, second) > 0);
        assertEquals(-1, ProductFields.comparator("name", false).compare(
                new Product(1, "Tea", "A", "A", 1),
                new Product(2, "Tea", "B", "B", 2)
        ));
    }

    @Test
    public void productFieldsPrivateConstructorCanBeCalledByReflection() throws Exception {
        Constructor<ProductFields> constructor = ProductFields.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        assertDoesNotThrow(() -> {
            constructor.newInstance();
        });
    }

    @Test
    public void selectQueryResultCopiesOuterList() {
        List<List<String>> selectedValues = new ArrayList<>();
        selectedValues.add(List.of("1", "Tea"));

        String message = new querylang.result.SelectQueryResult(selectedValues).message();
        selectedValues.add(List.of("2", "Pie"));

        assertEquals("1, Tea", message);
    }

    @Test
    public void mainPrintsResultsAndParsingErrors() {
        InputStream originalIn = System.in;
        PrintStream originalOut = System.out;
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        try {
            System.setIn(new ByteArrayInputStream("""
                    INSERT (Tea, Hot Shop, Vladimir, 5)
                    BROKEN
                    SELECT (id, name)
                    """.getBytes(StandardCharsets.UTF_8)));
            System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));

            Main.main(new String[0]);
        } finally {
            System.setIn(originalIn);
            System.setOut(originalOut);
        }

        assertEquals("""
                Product with id 0 was added successfully
                ERROR: Unexpected query name 'BROKEN'
                0, Tea
                """, out.toString(StandardCharsets.UTF_8));
    }

    private String execute(String command) {
        return execute(new Database(), command);
    }

    private String execute(Database database, String command) {
        ParsingResult<Query> result = new QueryParser().parse(command);
        assertTrue(result.isPresent());
        return result.getValue().execute(database).message();
    }

    private Database filledDatabase() {
        Database database = new Database();
        execute(database, "INSERT (Guitar, Yamaha, Tokyo, 12)");
        execute(database, "INSERT (Pie, Bakery, Moscow, 12)");
        execute(database, "INSERT (Tea, Hot Shop, Vladimir, 0)");
        return database;
    }

    private void assertParsingError(String command, String errorMessage) {
        ParsingResult<Query> result = new QueryParser().parse(command);

        assertTrue(result.isError());
        assertEquals(errorMessage, result.getErrorMessage());
    }

    private void assertFieldValue(String expectedValue, String fieldName, Product product) {
        FieldGetter getter = ProductFields.getter(fieldName);

        assertEquals(expectedValue, getter.getFieldValue(product));
    }
}
