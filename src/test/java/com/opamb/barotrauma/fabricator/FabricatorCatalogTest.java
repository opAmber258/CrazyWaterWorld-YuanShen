package com.opamb.barotrauma.fabricator;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 加工台配方表的纯解析测试（不加载 Minecraft 注册表）。 */
class FabricatorCatalogTest {

    private static final String SAMPLE = """
            {
              "recipes": [
                {
                  "id": "steel",
                  "output": "barotrauma:steel",
                  "count": 1,
                  "time": 5.0,
                  "money": 0,
                  "category": "Material",
                  "ingredients": [
                    {"item": "barotrauma:carbon", "count": 1},
                    {"item": "barotrauma:iron", "count": 2}
                  ]
                },
                {
                  "id": "wrench",
                  "output": "barotrauma:wrench",
                  "count": 1,
                  "time": 10.0,
                  "money": 0,
                  "category": "Equipment",
                  "ingredients": [{"item": "barotrauma:iron", "count": 2}]
                }
              ],
              "deconstruct": [
                {
                  "id": "steel",
                  "input": "barotrauma:steel",
                  "time": 5.0,
                  "outputs": [
                    {"item": "barotrauma:iron", "count": 2},
                    {"item": "barotrauma:carbon", "count": 1}
                  ]
                }
              ]
            }
            """;

    @Test
    void 解析配方与材料() {
        FabricatorCatalog.Catalog catalog = FabricatorCatalog.parse(new StringReader(SAMPLE));
        assertEquals(2, catalog.recipes().size());
        FabricatorCatalog.Recipe steel = catalog.recipe("steel");
        assertNotNull(steel);
        assertEquals("barotrauma:steel", steel.outputId());
        assertEquals(1, steel.count());
        assertEquals(5.0D, steel.time(), 1.0E-9D);
        assertEquals(2, steel.ingredients().size());
        assertEquals("barotrauma:iron", steel.ingredients().get(1).itemId());
        assertEquals(2, steel.ingredients().get(1).count());
        assertNull(catalog.recipe("不存在"));
    }

    @Test
    void 解析解构并按输入查找() {
        FabricatorCatalog.Catalog catalog = FabricatorCatalog.parse(new StringReader(SAMPLE));
        FabricatorCatalog.Deconstruct deconstruct = catalog.deconstruct("barotrauma:steel");
        assertNotNull(deconstruct);
        assertEquals(2, deconstruct.outputs().size());
        assertNull(catalog.deconstruct("barotrauma:iron"));
    }

    @Test
    void 分类按配方顺序去重() {
        FabricatorCatalog.Catalog catalog = FabricatorCatalog.parse(new StringReader(SAMPLE));
        assertEquals(java.util.List.of("Material", "Equipment"), catalog.categories());
    }

    @Test
    void emptyRodAndUraniumRecipes() throws IOException {
        try (Reader reader = Files.newBufferedReader(Path.of("src/main/resources/data/barotrauma/fabricator/recipes.json"))) {
            var catalog = FabricatorCatalog.parse(reader);
            var shell = catalog.recipe("empty_fuel_rod");
            assertEquals("barotrauma:empty_fuel_rod", shell.outputId());
            assertEquals(List.of("barotrauma:lead", "barotrauma:steel"),
                    shell.ingredients().stream().map(FabricatorCatalog.Ingredient::itemId).toList());
            assertEquals(List.of(2, 1), shell.ingredients().stream().map(FabricatorCatalog.Ingredient::count).toList());
            var salvage = catalog.deconstruct(shell.outputId()).outputs();
            assertEquals(List.of("barotrauma:lead", "barotrauma:steel"),
                    salvage.stream().map(FabricatorCatalog.Ingredient::itemId).toList());
            assertTrue(salvage.stream().allMatch(i -> i.count() == 1));
            for (String metal : List.of("uranium", "thorium", "fulgurium")) {
                var fill = catalog.recipe(metal + "_fuel_rod#empty");
                assertEquals("barotrauma:" + metal + "_fuel_rod", fill.outputId());
                assertEquals(1, fill.count());
                assertEquals(List.of("barotrauma:" + metal, shell.outputId()),
                        fill.ingredients().stream().map(FabricatorCatalog.Ingredient::itemId).toList());
                assertTrue(fill.ingredients().stream().allMatch(i -> i.count() == 1));
            }
            var volatileFill = catalog.recipe("volatile_fulgurium_fuel_rod#empty");
            assertEquals("barotrauma:volatile_fulgurium_fuel_rod", volatileFill.outputId());
            assertEquals(1, volatileFill.count());
            assertEquals(List.of("barotrauma:thorium", "barotrauma:fulgurium", shell.outputId()),
                    volatileFill.ingredients().stream().map(FabricatorCatalog.Ingredient::itemId).toList());
            assertTrue(volatileFill.ingredients().stream().allMatch(i -> i.count() == 1));
            assertFalse(catalog.recipes().stream().anyMatch(r -> r.outputId().equals(volatileFill.outputId())
                    && r.ingredients().size() == 2));
            var uranium = catalog.recipe("uranium_fuel_rod");
            assertEquals(List.of("barotrauma:uranium", "barotrauma:steel", "barotrauma:lead"),
                    uranium.ingredients().stream().map(FabricatorCatalog.Ingredient::itemId).toList());
            assertTrue(uranium.ingredients().stream().allMatch(i -> i.count() == 1));
            var refill = catalog.recipe("uranium_fuel_rod#2").ingredients().stream()
                    .filter(i -> i.itemId().equals(uranium.outputId())).findFirst().orElseThrow();
            assertFalse(refill.allows(71, 80));
            assertTrue(refill.allows(72, 80));
            assertTrue(refill.allows(79, 80));
            assertFalse(refill.allows(80, 80));
            var uraniumReturn = catalog.deconstruct(uranium.outputId()).outputs().stream()
                    .filter(i -> i.itemId().equals("barotrauma:uranium")).findFirst().orElseThrow();
            assertTrue(uraniumReturn.allows(3, 80));
            assertFalse(uraniumReturn.allows(4, 80));
        }
    }

    @Test
    void volatileRodRecipesRespectRemainingCondition() throws IOException {
        try (Reader reader = Files.newBufferedReader(Path.of("src/main/resources/data/barotrauma/fabricator/recipes.json"))) {
            var catalog = FabricatorCatalog.parse(reader);
            String id = "volatile_fulgurium_fuel_rod";
            var craft = catalog.recipe(id);
            assertEquals(25.0, craft.time());
            assertEquals(List.of("barotrauma:steel", "barotrauma:lead", "barotrauma:fulgurium", "barotrauma:thorium"),
                    craft.ingredients().stream().map(FabricatorCatalog.Ingredient::itemId).toList());
            assertEquals(List.of(1, 2, 1, 1), craft.ingredients().stream().map(FabricatorCatalog.Ingredient::count).toList());
            var refill = catalog.recipe(id + "#2");
            assertEquals(10.0, refill.time());
            var rod = refill.ingredients().stream().filter(i -> i.itemId().equals(craft.outputId()))
                    .findFirst().orElseThrow();
            assertFalse(rod.allows(359, 400));
            assertTrue(rod.allows(360, 400));
            assertTrue(rod.allows(399, 400));
            assertFalse(rod.allows(400, 400));
            var recycle = catalog.deconstruct(craft.outputId());
            assertEquals(15.0, recycle.time());
            assertEquals(4, recycle.outputs().stream().filter(i -> i.allows(19, 400)).count());
            assertEquals(List.of("barotrauma:steel", "barotrauma:lead"),
                    recycle.outputs().stream().filter(i -> i.allows(20, 400))
                            .map(FabricatorCatalog.Ingredient::itemId).toList());
        }
    }

    @Test
    void 仓库里的配方表自洽() throws IOException {
        Path path = Path.of("src/main/resources/data/barotrauma/fabricator/recipes.json");
        assertTrue(Files.exists(path), "配方表不存在，先跑 tools/gen_fabricator_recipes.py");
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            FabricatorCatalog.Catalog catalog = FabricatorCatalog.parse(reader);
            assertFalse(catalog.recipes().isEmpty(), "配方表为空");
            assertFalse(catalog.deconstructs().isEmpty(), "解构表为空");

            Set<String> ids = new HashSet<>();
            for (FabricatorCatalog.Recipe recipe : catalog.recipes()) {
                assertTrue(ids.add(recipe.id()), "配方 id 重复: " + recipe.id());
                assertTrue(recipe.outputId().startsWith("barotrauma:"), recipe.outputId());
                assertTrue(recipe.count() > 0, recipe.id());
                assertTrue(recipe.time() > 0.0D, recipe.id());
                assertFalse(recipe.category().isBlank(), recipe.id());
                assertFalse(recipe.ingredients().isEmpty(), recipe.id());
                for (FabricatorCatalog.Ingredient ingredient : recipe.ingredients()) {
                    assertTrue(ingredient.itemId().startsWith("barotrauma:"), ingredient.itemId());
                    assertTrue(ingredient.count() > 0, recipe.id());
                }
            }
            for (FabricatorCatalog.Deconstruct entry : catalog.deconstructs()) {
                assertTrue(entry.inputId().startsWith("barotrauma:"), entry.inputId());
                assertTrue(entry.time() > 0.0D, entry.inputId());
                assertFalse(entry.outputs().isEmpty(), entry.inputId());
            }
        }
    }

    @Test
    void 组合分类按第一个标签归类() throws IOException {
        String json = """
                {"recipes":[
                  {"id":"cell","output":"barotrauma:cell","count":1,"time":1.0,"money":0,
                   "category":"Equipment,Electrical","ingredients":[]},
                  {"id":"wrench","output":"barotrauma:wrench","count":1,"time":1.0,"money":0,
                   "category":"Equipment","ingredients":[]}
                ],"deconstruct":[]}
                """;
        FabricatorCatalog.Catalog catalog = FabricatorCatalog.parse(new StringReader(json));
        assertEquals("Equipment", catalog.recipe("cell").category());
        assertEquals(List.of("Equipment"), catalog.categories());
    }
}
