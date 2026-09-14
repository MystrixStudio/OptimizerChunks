from pathlib import Path
import json

ROOT=Path(__file__).resolve().parents[1]

def text(p): return (ROOT/p).read_text(encoding='utf-8')
def req(h,*tokens,ctx):
    for t in tokens:
        if t not in h: raise AssertionError(f'{ctx}: missing {t!r}')

def main():
    cfg=text('src/main/java/com/optimizechunks/config/OptimizeChunksConfig.java')
    manager=text('src/main/java/com/optimizechunks/config/ConfigManager.java')
    spawn=text('src/main/java/com/optimizechunks/governor/SpawnGovernor.java')
    policy=text('src/main/java/com/optimizechunks/governor/EntityPolicy.java')
    limits=text('src/main/java/com/optimizechunks/governor/EntityLimitGovernor.java')
    props=text('gradle.properties')
    req(props,'version=1.6.2',ctx='version')
    req(cfg,'pressureEntityCount = 7000','criticalEntityCount = 11000','emergencyEntityCount = 15000',
        'delegateParasitePopulationAdmission = true','"minecraft:horse"',ctx='config defaults')
    for source in ['zombie','skeleton','creeper','spider','enderman','phantom','chicken','cow','pig','sheep','horse','villager','pillager','vindicator','evoker','ravager','vex']:
        req(cfg,f'"minecraft:{source}"',ctx='canonical replacement source roster')
    req(spawn,'group == SpawnGroup.MONSTER || group == SpawnGroup.CREATURE',
        'preserveParasiteReplacementSourceSpawning','EntityPolicy.parasiteOutbreakLoaded()',ctx='source spawn preservation')
    req(policy,'isParasiteReplacementSource','delegatesPopulationAdmissionToOwner',
        '"mythicus_pa".equals(id.getNamespace())',ctx='compatibility policy')
    req(limits,'if (EntityPolicy.isParasiteReplacementSource(entity)) return true;',
        'EntityPolicy.delegatesPopulationAdmissionToOwner(entity)',ctx='population admission bypass')
    req(manager,'upgradeStockHighPresenceProfile','pressureEntityCount = 7000','criticalEntityCount = 11000',
        'emergencyEntityCount = 15000','delegateParasitePopulationAdmission = true',
        'for (String source : defaults.parasiteReplacementSourceEntities)',ctx='self-healing migration')
    for f in ['optimizechunks.example.json','optimizechunks.production-1.6.2.json']:
        data=json.loads((ROOT/f).read_text(encoding='utf-8'))
        assert data['compatibility']['delegateParasitePopulationAdmission'] is True
        assert 'minecraft:horse' in data['compatibility']['parasiteReplacementSourceEntities']
        assert data['spawning']['critical']['monster']==1
        assert data['spawning']['critical']['creature']==1
        assert data['performance']['pressureEntityCount']==7000
    print('Validated OptimizeChunks 1.6.2 parasite source preservation, Horse, population delegation and high-presence profile')

if __name__=='__main__': main()
