from pathlib import Path
import json

ROOT = Path(__file__).resolve().parents[1]

def text(path):
    return (ROOT / path).read_text(encoding='utf-8')

def req(haystack, *tokens, ctx):
    for token in tokens:
        if token not in haystack:
            raise AssertionError(f'{ctx}: missing {token!r}')

def main():
    cfg = text('src/main/java/com/optimizechunks/config/OptimizeChunksConfig.java')
    manager = text('src/main/java/com/optimizechunks/config/ConfigManager.java')
    spawn = text('src/main/java/com/optimizechunks/governor/SpawnGovernor.java')
    policy = text('src/main/java/com/optimizechunks/governor/EntityPolicy.java')
    limits = text('src/main/java/com/optimizechunks/governor/EntityLimitGovernor.java')
    props = text('gradle.properties')

    req(props, 'version=1.6.3', ctx='version')
    req(cfg,
        'preserveParasiteReplacementSourceSpawning = true',
        'parasiteSourcesBypassNaturalSpawnBlockers = true',
        'delegateParasitePopulationAdmission = true',
        ctx='compatibility defaults')
    req(spawn,
        'boolean parasiteSourceLane',
        'parasiteSourcesBypassNaturalSpawnBlockers',
        'if (parasiteSourceLane)',
        'blockAllNaturalSpawning',
        ctx='source lane must precede broad blockers')
    assert spawn.index('parasiteSourcesBypassNaturalSpawnBlockers') < spawn.index('blockAllNaturalSpawning')
    req(policy,
        'isParasiteReplacementSource',
        'delegatesPopulationAdmissionToOwner',
        ctx='owner delegation')
    req(limits,
        'if (EntityPolicy.isParasiteReplacementSource(entity)) return true;',
        'EntityPolicy.delegatesPopulationAdmissionToOwner(entity)',
        ctx='population admission')
    req(manager,
        'c.compatibility.parasiteSourcesBypassNaturalSpawnBlockers = true;',
        ctx='autosafe repair')

    for filename in ['optimizechunks.example.json', 'optimizechunks.production-1.6.3.json']:
        data = json.loads((ROOT / filename).read_text(encoding='utf-8'))
        assert data['compatibility']['parasiteSourcesBypassNaturalSpawnBlockers'] is True
        assert data['compatibility']['delegateParasitePopulationAdmission'] is True

    print('Validated OptimizeChunks 1.6.3 Mythicus source-lane authority and population delegation')

if __name__ == '__main__':
    main()
