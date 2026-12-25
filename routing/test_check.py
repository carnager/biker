import unittest

from check import CASES, WAYS, assess


def synthetic(coords, tags="highway=residential"):
    return {"geometry": {"coordinates": coords},
            "properties": {"messages": [[], [""] * 9 + [tags]]}}


class RouteChecks(unittest.TestCase):
    def test_detour_between_valid_checkpoints(self):
        case = CASES["B"]
        route = synthetic([case["entry"], [7.144, 51.263], case["exit"], case["end"]])
        with self.assertRaisesRegex(ValueError, "Abweichung"):
            assess(case, route)

    def test_wrong_exit(self):
        case = CASES["C"]
        with self.assertRaisesRegex(ValueError, "Kontrollstelle"):
            assess(case, synthetic([case["start"], case["end"]]))

    def test_forbidden_shortcut_despite_misleading_tags(self):
        case = CASES["D"]
        route = synthetic(WAYS["avoid"][str(case["avoid"])])
        with self.assertRaisesRegex(ValueError, "Abweichung"):
            assess(case, route)

    def test_wrong_way_type(self):
        case = CASES["D"]
        route = synthetic([case["start"], case["end"]], "highway=footway bicycle=no")
        with self.assertRaisesRegex(ValueError, "Unerwarteter Weg"):
            assess(case, route)


if __name__ == "__main__":
    unittest.main()
