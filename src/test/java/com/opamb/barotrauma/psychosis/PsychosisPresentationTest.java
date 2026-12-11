package com.opamb.barotrauma.psychosis;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PsychosisPresentationTest {
    @Test
    void whispersStayUncertaintyFocusedAndBilingual() throws Exception {
        JsonObject zh = readLang("zh_cn.json");
        JsonObject en = readLang("en_us.json");
        Map<String, String> expectedZh = Map.of(
                "hatch", "刚才……是舱门的声音吗？",
                "behind", "我是不是忘了关哪扇门？",
                "listen", "灯好像闪了一下。",
                "pump", "泵刚才是不是停了一下？",
                "not_alone", "我记得这里刚才明明不是这样的。");
        Map<String, String> expectedEn = Map.of(
                "hatch", "Was that the hatch just now?",
                "behind", "Did I forget to close a door?",
                "listen", "The lights flickered… didn't they?",
                "pump", "Did the pump stop for a moment?",
                "not_alone", "I could have sworn this room looked different.");
        assertEquals(expectedZh.size(), expectedEn.size());
        for (String id : expectedZh.keySet()) {
            String key = "psychosis.whisper." + id;
            assertEquals(expectedZh.get(id), zh.get(key).getAsString());
            assertEquals(expectedEn.get(id), en.get(key).getAsString());
        }
        long zhCount = zh.entrySet().stream().filter(entry -> entry.getKey().startsWith("psychosis.whisper.")).count();
        long enCount = en.entrySet().stream().filter(entry -> entry.getKey().startsWith("psychosis.whisper.")).count();
        assertEquals(5, zhCount);
        assertEquals(5, enCount);
    }

    @Test
    void presetAndPageKeysExistInBothLanguages() throws Exception {
        JsonObject zh = readLang("zh_cn.json");
        JsonObject en = readLang("en_us.json");
        for (PsychosisPreset preset : PsychosisPreset.values()) {
            assertTrue(zh.has(preset.translationKey()), preset::id);
            assertTrue(en.has(preset.translationKey()), preset::id);
            assertTrue(zh.has(preset.descriptionKey()), preset::descriptionKey);
            assertTrue(en.has(preset.descriptionKey()), preset::descriptionKey);
        }
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            assertTrue(zh.has(channel.translationKey()), channel::id);
            assertTrue(en.has(channel.translationKey()), channel::id);
        }
        assertTrue(zh.has("psychosis.preset_page"), "psychosis.preset_page");
        assertTrue(en.has("psychosis.preset_page"), "psychosis.preset_page");
    }

    private static JsonObject readLang(String name) throws Exception {
        Path path = Path.of("src/main/resources/assets/barotrauma/lang", name);
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }
}
