import torch
from torch import nn

from ..config import DktConfig
from ..torch_training import TorchBaseline


class DktNetwork(nn.Module):
    def __init__(self, skills: int, config: DktConfig) -> None:
        super().__init__()
        self.interactions = nn.Embedding(2 * skills, config.hidden_size)
        self.lstm = nn.LSTM(config.hidden_size, config.hidden_size, batch_first=True)
        self.dropout = nn.Dropout(config.dropout)
        self.output = nn.Linear(config.hidden_size, skills)

    def forward(
        self,
        history_skill: torch.Tensor,
        history_correct: torch.Tensor,
        target_skill: torch.Tensor,
        _target_item: torch.Tensor,
    ) -> torch.Tensor:
        states, _ = self.lstm(self.interactions(history_skill * 2 + history_correct))
        logits = self.output(self.dropout(states))
        return logits.gather(-1, target_skill.unsqueeze(-1)).squeeze(-1)


class Dkt(TorchBaseline):
    name = "dkt"

    def __init__(self, config: DktConfig, skill_count: int, item_count: int, max_seq_len: int) -> None:
        super().__init__(config, skill_count, item_count, max_seq_len)
        self.config = config

    def build_network(self) -> nn.Module:
        return DktNetwork(self.skill_count, self.config)
