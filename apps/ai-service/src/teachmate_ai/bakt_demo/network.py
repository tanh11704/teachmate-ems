"""Item-agnostic BAKT network (same module names as the research code, so its state_dict loads strictly).

Input at position t: [topic_emb(topic) + Linear(b)] ++ correct_emb(correct) ++ Linear(behaviour features)
-> fusion (Linear + ReLU) -> GRU -> h_t.
Head 1: logit of P(correct at t+1) = MLP([h_t, item part of t+1]).
Head 2: ability per topic theta_t = Linear(h_t) (returned for comparison only).
"""

import torch
from torch import nn


class BaktNoId(nn.Module):
    def __init__(self, n_topics: int, n_feats: int, emb_dim: int, hidden: int) -> None:
        super().__init__()
        d = emb_dim
        self.topic_emb = nn.Embedding(n_topics, d)
        self.b_proj = nn.Linear(1, d)
        self.correct_emb = nn.Embedding(2, d)
        self.feat_proj = nn.Linear(n_feats, d)
        self.fusion = nn.Sequential(nn.Linear(3 * d, d), nn.ReLU(), nn.Dropout(0.0))
        self.rnn = nn.GRU(d, hidden, batch_first=True)
        self.head1 = nn.Sequential(
            nn.Linear(hidden + d, hidden), nn.ReLU(), nn.Dropout(0.0), nn.Linear(hidden, 1)
        )
        self.head2 = nn.Linear(hidden, n_topics)

    def item_part(self, topic: torch.Tensor, b: torch.Tensor) -> torch.Tensor:
        return self.topic_emb(topic) + self.b_proj(b.unsqueeze(-1))

    def encode(self, topic, b, correct, feats) -> torch.Tensor:
        parts = [self.item_part(topic, b), self.correct_emb(correct), self.feat_proj(feats)]
        h, _ = self.rnn(self.fusion(torch.cat(parts, dim=-1)))
        return h

    @torch.no_grad()
    def predict(self, topic, b, correct, feats, next_topic, next_b) -> tuple[torch.Tensor, torch.Tensor]:
        """Inputs are 1-D over the history (length n >= 1). Returns (logit for the next item or NaN, theta (n, K))."""
        h = self.encode(topic[None], b[None], correct[None], feats[None])[0]  # (n, hidden)
        theta = self.head2(h)
        if next_topic is None:
            return torch.tensor(float("nan")), theta
        nxt = self.item_part(next_topic.reshape(1), next_b.reshape(1))[0]
        return self.head1(torch.cat([h[-1], nxt]))[0], theta
