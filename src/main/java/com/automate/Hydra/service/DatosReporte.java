package com.automate.Hydra.service;

import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.GeoItem;

import java.util.List;

public record DatosReporte(List<BpmItem> bpm, List<GeoItem> geolocalizacion) {
}
