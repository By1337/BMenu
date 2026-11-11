package dev.by1337.bmenu.command;

import dev.by1337.bmenu.factory.MenuFilePostprocessor;
import dev.by1337.bmenu.loader.MenuLoader;
import dev.by1337.bmenu.menu.Menu;
import dev.by1337.bmenu.menu.command.MenuCommands;
import dev.by1337.plc.PlaceholderApplier;
import dev.by1337.yaml.YamlMap;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MenuNavigationCommandsTest {
    private final Menu current = mock(Menu.class);
    private final Menu destination = mock(Menu.class);
    private final MenuLoader loader = mock(MenuLoader.class);
    private final Player viewer = mock(Player.class);

    private void execute(String yaml, PlaceholderApplier placeholders) {
        when(current.getCommands()).thenReturn(MenuCommands.getCommands());
        when(current.viewer()).thenReturn(viewer);
        when(current.loader()).thenReturn(loader);
        var source = YamlMap.loadFromString(yaml).get("on_click");
        var decoded = Commands.DECODER.decode(source);
        assertFalse(decoded.hasError(), () -> String.valueOf(decoded.error()));
        try (var context = ExecuteContext.of(current)) {
            assertTrue(decoded.getOrThrow().test(context, placeholders));
            // Reuse the handler to exercise the compiled command path as well.
            assertTrue(decoded.getOrThrow().test(context, placeholders));
        }
    }

    @Test
    void auctionCategoryOpensAndPassesItsCategory() {
        when(loader.create("bauc:home", viewer, current)).thenReturn(destination);
        execute("""
                on_click:
                  - open:
                      menu: 'bauc:home'
                      category: 'armor'
                """, text -> text);

        verify(destination, times(2)).addArgument("category", "armor");
        verify(destination, never()).addArgument(eq("menu"), anyString());
        verify(current, times(2)).setUpperMenu(destination);
        verify(destination, times(2)).open();
    }

    @Test
    void plainOpenStillWorks() {
        when(loader.create("bauc:select_category", viewer, current)).thenReturn(destination);
        execute("on_click: {open: 'bauc:select_category'}", text -> text);

        verify(destination, times(2)).open();
    }

    @Test
    void rentalConfirmationPreservesMergedArgumentsAndNestedLore() {
        when(current.getCommands()).thenReturn(MenuCommands.getCommands());
        when(current.viewer()).thenReturn(viewer);
        when(current.loader()).thenReturn(loader);
        when(loader.create("auc_rent:confirm", viewer, current)).thenReturn(destination);
        var yaml = MenuFilePostprocessor.apply("""
                defaults:
                  confirm_open: &eco_confirm_open
                    menu: auc_rent:confirm
                    slot_count: '{slot_count}'
                    perm: '{perm}'
                    take_balance_command: 'eco take %player_name% {eco_price}'
                    price: '{eco_price}'
                    is_pp: false
                  base_lore: &base_lore
                    - 'Price: {eco_price}'
                    - 'Quoted "value", with = and \\ path'
                on_click:
                  - open:
                      <<+: *eco_confirm_open
                      lore:
                        - *base_lore
                        - ''
                        - 'Rental active'
                """);
        var commands = Commands.DECODER.decode(yaml.get("on_click")).getOrThrow();
        try (var context = ExecuteContext.of(current)) {
            for (String price : List.of("350000", "400000")) {
                assertTrue(commands.test(context, text -> text.replace("{slot_count}", "1")
                        .replace("{perm}", "auc.boost.rent1").replace("{eco_price}", price)
                        .replace("%player_name%", "Atos")));
                verify(destination).addArgument("price", price);
                verify(destination).addArgument("take_balance_command", "eco take Atos " + price);
                verify(destination).addArgument("lore", "Price: " + price + "\nQuoted \"value\", with = and \\ path\n\nRental active");
            }
        }
        verify(destination, times(2)).addArgument("is_pp", "false");
        verify(destination, times(2)).addArgument("slot_count", "1");
        verify(destination, times(2)).addArgument("perm", "auc.boost.rent1");
        verify(destination, times(2)).open();
    }

    @Test
    void backWithArgumentsUpdatesThePreviousMenuBeforeReopening() {
        when(current.previousMenu()).thenReturn(destination);
        execute("on_click: {back: {category: armor}}", text -> text);

        var order = inOrder(destination);
        for (int i = 0; i < 2; i++) {
            order.verify(destination).addArgument("category", "armor");
            order.verify(destination).reopen();
        }
        verifyNoInteractions(loader);
    }

    @Test
    void backOrOpenWithArgumentsReopensAnExistingMenu() {
        when(current.previousMenu()).thenReturn(destination);
        execute("on_click: {back_or_open: {menu: 'bauc:home', category: armor}}", text -> text);

        verify(destination, times(2)).addArgument("category", "armor");
        verify(destination, times(2)).reopen();
        verifyNoInteractions(loader);
    }

    @Test
    void backOrOpenWithArgumentsCreatesAMenuWhenThereIsNoPreviousMenu() {
        when(loader.create("bauc:home", viewer, current)).thenReturn(destination);
        execute("on_click: {back_or_open: {menu: 'bauc:home', category: armor}}", text -> text);

        verify(destination, times(2)).addArgument("category", "armor");
        verify(current, times(2)).setUpperMenu(destination);
        verify(destination, times(2)).open();
        verify(destination, never()).reopen();
    }

    @Test
    void historicalUnbracketedCommandNamesRemainAvailable() {
        when(current.viewer()).thenReturn(viewer);
        when(current.loader()).thenReturn(loader);
        when(current.previousMenu()).thenReturn(destination);
        when(loader.create("bauc:home", viewer, current)).thenReturn(destination);
        try (var context = ExecuteContext.of(current)) {
            for (String command : List.of("open_with_args", "back_with_args", "back_or_open_with_args")) {
                var compiled = MenuCommands.getCommands().compile(command + " \"menu\"=\"bauc:home\",\"category\"=\"armor\"");
                assertNotNull(compiled, command);
                compiled.execute(context);
            }
        }
        verify(destination, times(3)).addArgument("category", "armor");
        verify(destination).open();
        verify(destination, times(2)).reopen();
    }
}
