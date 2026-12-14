package com.warehouse.ui;

import com.warehouse.service.WarehouseService;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Issue;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The "Receive purchase order" CLI flow (menu [17], KAN-96) with a mocked service.
 * All tests go through run(), so the menu routing is covered too.
 * The rules themselves (AC1-7) are in WarehouseServiceTest and ReceivePurchaseOrderIntegrationTest.
 */
@Tag("unit")
@Epic("CLI")
@Feature("Purchase order")
@Story("Receive purchase order")
@Issue("KAN-96")
@ExtendWith(MockitoExtension.class)
@DisplayName("WarehouseUI - receive purchase order [17] (KAN-96)")
class WarehouseUIReceivePurchaseOrderTest {

    private static final String CONFIRMATION = "Purchase order #5 received in bin 3.";

    @Mock private WarehouseService service;

    private final InputStream originalIn = System.in;
    private final PrintStream originalOut = System.out;
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    @BeforeEach
    void captureOutput() {
        System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreConsole() {
        System.setIn(originalIn);
        System.setOut(originalOut);
    }

    /** The UI builds its Scanner in the constructor, so the input must be set first. */
    private WarehouseUI uiWithInput(String... lines) {
        String input = String.join("\n", lines) + "\n";
        System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        return new WarehouseUI(service);
    }

    private String output() {
        return output.toString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("Menu shows option [17] Receive purchase order")
    void menuShowsOption() throws Exception {
        uiWithInput("0").run();

        assertTrue(output().contains("[17] Receive purchase order"), output());
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("AC1 - order ID then bin ID go to the service in that order, confirmation is shown")
    void happyPath() throws Exception {
        uiWithInput("17", "5", "3", "0").run();

        verify(service).receivePurchaseOrder(5, 3);
        assertTrue(output().contains("✔ " + CONFIRMATION), output());
    }

    @Test
    @DisplayName("AC4 - order not OPEN: service message shown, no confirmation, menu keeps running")
    void orderNotOpen() throws Exception {
        doThrow(new IllegalStateException("Order is already COMPLETED."))
                .when(service).receivePurchaseOrder(5, 3);

        uiWithInput("17", "5", "3", "0").run();

        assertTrue(output().contains("✘ Order is already COMPLETED."), output());
        assertFalse(output().contains(CONFIRMATION), output());
    }

    @Test
    @DisplayName("AC5 - unknown order: service message shown, no confirmation, menu keeps running")
    void unknownOrder() throws Exception {
        doThrow(new IllegalArgumentException("No purchase order found with ID: 5."))
                .when(service).receivePurchaseOrder(5, 3);

        uiWithInput("17", "5", "3", "0").run();

        assertTrue(output().contains("✘ No purchase order found with ID: 5."), output());
        assertFalse(output().contains(CONFIRMATION), output());
    }

    @Test
    @DisplayName("AC6 - unknown bin: service message shown, no confirmation, menu keeps running")
    void unknownBin() throws Exception {
        doThrow(new IllegalArgumentException("No bin found with id: 3."))
                .when(service).receivePurchaseOrder(5, 3);

        uiWithInput("17", "5", "3", "0").run();

        assertTrue(output().contains("✘ No bin found with id: 3."), output());
        assertFalse(output().contains(CONFIRMATION), output());
    }

    @Test
    @DisplayName("AC7 - storage error: generic storage message shown, no confirmation")
    void storageError() throws Exception {
        doThrow(new SQLException("disk full")).when(service).receivePurchaseOrder(5, 3);

        uiWithInput("17", "5", "3", "0").run();

        assertTrue(output().contains("Something went wrong in the storage layer."), output());
        assertFalse(output().contains(CONFIRMATION), output());
    }

    @Test
    @DisplayName("Letters instead of an order ID: error shown, nothing sent to the service")
    void lettersAsOrderId() throws Exception {
        uiWithInput("17", "abc", "0").run();

        verify(service, never()).receivePurchaseOrder(anyInt(), anyInt());
        assertTrue(output().contains("Enter a valid number."), output());
    }

    @Test
    @DisplayName("Letters instead of a bin ID: error shown, nothing sent to the service")
    void lettersAsBinId() throws Exception {
        uiWithInput("17", "5", "abc", "0").run();

        verify(service, never()).receivePurchaseOrder(anyInt(), anyInt());
        assertTrue(output().contains("Enter a valid number."), output());
    }
}
