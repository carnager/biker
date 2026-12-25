"""Run the independent geometry checks on all four generated profiles."""
from check import CASES, prepare, route, assess

if __name__ == "__main__":
    prepare()
    failed = False
    for profile in ('everyday','direct','relaxed','sport'):
        for name, case in CASES.items():
            f = route(case,profile)
            p = f['properties']
            try:
                used = assess(case,f)
                if name == 'D':
                    for row in p['messages'][1:]:
                        tags = row[9].split()
                        if 'reversedirection=yes' in tags and 'oneway=yes' in tags and 'oneway:bicycle=no' not in tags:
                            raise ValueError('Einbahnstraße entgegen der Fahrtrichtung')
                print(profile,name,p['track-length'],'m',p['total-time'],'s',used,'m Trasse')
            except ValueError as exc:
                print(profile,name,exc)
                failed = True
    raise SystemExit(int(failed))
