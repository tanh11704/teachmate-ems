# bakt-noid-eedi-demo-v1

Model for the thesis-defence demo page "Luyện tập (Demo)". Exported by the teachmate-research repo
(`scripts/export_demo_bundle.py`, branch `bakt`). ai-service loads it from here by default.

| File                                     | What it is                                                                                                 |
| ---------------------------------------- | ---------------------------------------------------------------------------------------------------------- |
| `bakt-noid-s42.pt`, `-s43.pt`, `-s44.pt` | BAKT-noid weights (PyTorch state_dict), 3-seed ensemble                                                    |
| `bundle.json`                            | architecture, Platt calibration, stacking S2 coefficients, level b, topic list, sha256 of each weight file |
| `item_params.json`                       | item difficulties b of the 36 demo items, calibrated with `irt-calibrate` on synthetic responses           |
| `golden.json`                            | reference predictions; `tests/test_bakt_demo.py::test_parity_with_research_bundle` checks against it       |

Trained on Eedi NeurIPS 2020 data (CC BY-NC-ND 4.0): non-commercial thesis demo and report only.
Not for real students and not for commercial use.
