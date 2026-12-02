package com.opamb.barotrauma.mission;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.campaign.CampaignMap;
import com.opamb.barotrauma.campaign.CampaignMapGeometry;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.MapNode;
import com.opamb.barotrauma.data.MissionSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/** Reachable ordinary station branches from the 1.15.33.2 mission event sets. */
final class ColdCavernsMissionEvents {
    private enum Pool {
        CARGO("cargochemicals", "cargonitroglycerin", "cargoconstructionminerals",
                "cargosecurityminerals", "cargomeditems"),
        WEAPONS("cargoweaponscoalition"), EXPLOSIVES("cargocompoundn"),
        MONSTER("killlargecrawler"), SWARM("killcrawlerswarm1", "killspinelingswarm1", "killmudraptors1"),
        ADVANCED_MONSTER("killhammerhead", "killmoloch"),
        MAIN_PATH("quartzcollection", "pyromorphitecollection", "uraniumcollection_small"),
        MINING_1("quartzcollection", "pyromorphitecollection", "uraniumcollection_small",
                "diamondcollection", "galenacollection"),
        MINING_2("uraniumcollection", "triphylitecollection", "langbeinitecollection", "ilmenitechamositecollection"),
        ESCORT_COALITION("escort1"), ESCORT_SEPARATISTS("escort1separatists"),
        TUTORIAL("cargoconstructionminerals");

        private final List<String> templates;

        Pool(String... templates) {
            this.templates = List.of(templates);
        }
    }

    private ColdCavernsMissionEvents() {}

    static List<Integer> publish(ServerLevel level, CampaignState campaign, MapNode station,
                                 MissionSavedData data, List<Integer> destinations) {
        if (!station.generated() || !station.biome().equals("coldcaverns")) {
            return data.grantStationEvents(station.id(), destinations, MissionSavedData.GRANTS_PER_VISIT,
                    (mission, to) -> MissionNpc.canPublishOn(mission, station, campaign.node(to)));
        }
        RandomSource random = level.random;
        float difficulty = station.id() == CampaignMap.START_NODE ? 0
                : station.mapX() * 100F / CampaignMapGeometry.WIDTH;
        List<Integer> published = new ArrayList<>();
        List<Pool> pools = station.locationType().equals("tutorialoutpost") ? List.of(Pool.TUTORIAL)
                : selectPools(Math.min(14.9F, difficulty), station.faction(), random);
        for (Pool pool : pools) {
            List<String> available = pool.templates.stream().filter(template -> !offered(data, station, template)).toList();
            if (available.isEmpty()) continue;
            String template = available.get(random.nextInt(available.size()));
            int templateId = templateId(template);
            Mission mission = data.missions().get(templateId);
            // The selected branch can end without an offer. Substituting an implemented template
            // here would change its availability relative to the unsupported branches.
            if (mission == null) {
                BarotraumaMod.LOGGER.info("[missions] 站点 #{} 选中 {} / {}，目标链尚未接入",
                        station.id(), pool, template);
                continue;
            }
            List<Integer> targets = destinations.stream().filter(target ->
                    MissionNpc.canPublishOn(mission, station, campaign.node(target))).toList();
            if (targets.isEmpty()) continue;
            int destination = selectDestination(campaign, station, data, targets, random);
            int id = data.publishStationOffer(station.id(), templateId, destination, pool != Pool.TUTORIAL);
            if (id >= 0) {
                published.add(id);
                BarotraumaMod.LOGGER.info("[missions] 站点 #{} → #{} 发布 {} / {}（实例 #{}）",
                        station.id(), destination, pool, template, id);
            }
        }
        return List.copyOf(published);
    }

    private static List<Pool> selectPools(float difficulty, String faction, RandomSource random) {
        List<Pool> pools = new ArrayList<>();
        if (difficulty <= 1) pools.addAll(List.of(Pool.CARGO, Pool.MONSTER, Pool.MAIN_PATH));
        if (difficulty >= 1 && difficulty <= 5) {
            pools.add(cargo(faction, 25, random));
            pools.add(random.nextInt(100) < 25 ? Pool.SWARM : Pool.MONSTER);
            pools.add(random.nextBoolean() ? Pool.MAIN_PATH : Pool.MINING_1);
        }
        if (difficulty >= 5) {
            List<Integer> groups = new ArrayList<>(List.of(0, 1, 2));
            for (int i = 0; i < 2; i++) {
                int group = groups.remove(random.nextInt(groups.size()));
                pools.add(switch (group) {
                    case 0 -> cargo(faction, 50, random);
                    case 1 -> advancedMonster(random.nextInt(100));
                    default -> random.nextInt(100) < 75 ? Pool.MINING_1 : Pool.MINING_2;
                });
            }
            if (faction.equals("coalition")) pools.add(Pool.ESCORT_COALITION);
            if (faction.equals("separatists")) pools.add(Pool.ESCORT_SEPARATISTS);
        }
        return pools;
    }

    private static Pool cargo(String faction, int factionWeight, RandomSource random) {
        Pool factionPool = switch (faction) {
            case "coalition" -> Pool.WEAPONS;
            case "separatists" -> Pool.EXPLOSIVES;
            default -> Pool.CARGO;
        };
        return factionPool != Pool.CARGO && random.nextInt(50 + factionWeight) >= 50 ? factionPool : Pool.CARGO;
    }

    private static Pool advancedMonster(int roll) {
        if (roll < 20) return Pool.SWARM;
        return roll < 60 ? Pool.MONSTER : Pool.ADVANCED_MONSTER;
    }

    private static int templateId(String originalId) {
        var templates = MissionCatalog.offers();
        for (int i = 0; i < templates.size(); i++) {
            if (templates.get(i).id().equals(originalId)) return i + 1;
        }
        return -1;
    }

    private static boolean offered(MissionSavedData data, MapNode station, String originalId) {
        int template = templateId(originalId);
        return template > 0 && data.offerIds(station.id()).stream().anyMatch(id -> Mission.templateId(id) == template);
    }

    private static int selectDestination(CampaignState campaign, MapNode station, MissionSavedData data,
                                         List<Integer> targets, RandomSource random) {
        var existing = data.offerIds(station.id());
        double[] weights = new double[targets.size()];
        double total = 0;
        for (int i = 0; i < targets.size(); i++) {
            int destination = targets.get(i);
            double weight = campaign.passed().contains(CampaignMap.edgeKey(station.id(), destination)) ? 0.2 : 1;
            int displacement = campaign.node(destination).mapX() - station.mapX();
            weight = displacement < 0 ? weight * 0.1 : weight + (2 - weight) * Math.min(1, displacement / 300.0);
            long offers = existing.stream().filter(id -> data.offerDestination(station.id(), id) == destination).count();
            if (offers > 0) weight /= 2 * offers;
            weights[i] = Math.max(0.0001, weight);
            total += weights[i];
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < targets.size() - 1; i++) {
            roll -= weights[i];
            if (roll < 0) return targets.get(i);
        }
        return targets.get(targets.size() - 1);
    }
}
