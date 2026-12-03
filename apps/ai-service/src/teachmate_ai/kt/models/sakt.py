import torch
from torch import nn

from ..config import SaktConfig
from ..torch_training import TorchBaseline


class SaktNetwork(nn.Module):
    def __init__(self, skills: int, items: int, max_seq_len: int, config: SaktConfig) -> None:
        super().__init__()
        dim = config.embed_dim
        self.interactions = nn.Embedding(2 * skills, dim)
        self.exercises = nn.Embedding(items, dim)
        self.positions = nn.Embedding(max_seq_len - 1, dim)
        self.attention = nn.MultiheadAttention(
            dim, config.num_heads, dropout=config.dropout, batch_first=True
        )
        self.attention_norm = nn.LayerNorm(dim)
        self.feed_forward = nn.Sequential(
            nn.Linear(dim, dim), nn.ReLU(), nn.Dropout(config.dropout), nn.Linear(dim, dim)
        )
        self.output_norm = nn.LayerNorm(dim)
        self.dropout = nn.Dropout(config.dropout)
        self.output = nn.Linear(dim, 1)

    def forward(
        self,
        history_skill: torch.Tensor,
        history_correct: torch.Tensor,
        _target_skill: torch.Tensor,
        target_item: torch.Tensor,
    ) -> torch.Tensor:
        query = self.exercises(target_item)
        steps = target_item.shape[1]
        positions = torch.arange(steps, device=query.device)
        history = self.interactions(history_skill * 2 + history_correct) + self.positions(positions)
        # Query slot j represents the target immediately after history slot j.
        future = positions[None, :] > positions[:, None]
        attended, _ = self.attention(query, history, history, attn_mask=future, need_weights=False)
        state = self.attention_norm(query + self.dropout(attended))
        state = self.output_norm(state + self.dropout(self.feed_forward(state)))
        return self.output(self.dropout(state)).squeeze(-1)


class Sakt(TorchBaseline):
    name = "sakt"

    def __init__(self, config: SaktConfig, skill_count: int, item_count: int, max_seq_len: int) -> None:
        super().__init__(config, skill_count, item_count, max_seq_len)
        self.config = config

    def build_network(self) -> nn.Module:
        return SaktNetwork(self.skill_count, self.item_count, self.max_seq_len, self.config)
