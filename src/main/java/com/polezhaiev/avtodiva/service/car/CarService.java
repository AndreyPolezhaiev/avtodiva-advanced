package com.polezhaiev.avtodiva.service.car;

import com.polezhaiev.avtodiva.exception.ConflictException;
import com.polezhaiev.avtodiva.exception.EntityNotFoundException;
import com.polezhaiev.avtodiva.dto.car.CarResponseDto;
import com.polezhaiev.avtodiva.dto.car.CreateCarRequestDto;
import com.polezhaiev.avtodiva.mapper.CarMapper;
import com.polezhaiev.avtodiva.model.Car;
import com.polezhaiev.avtodiva.repository.CarRepository;
import com.polezhaiev.avtodiva.service.schedule.ScheduleSlotService;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@Transactional
@RequiredArgsConstructor
public class CarService {
    private final CarRepository carRepository;
    private final ScheduleSlotService scheduleSlotService;
    private final CarMapper carMapper;

    public CarResponseDto save(CreateCarRequestDto requestDto) {
        if (carRepository.existsByNameIgnoreCase(requestDto.getName())) {
            throw new ConflictException("Car with name '" + requestDto.getName() + "' already exists!");
        }

        Car car = carMapper.toModel(requestDto);
        car.setSlots(new ArrayList<>());

        Car savedCar = carRepository.save(car);

        return carMapper.toResponseDto(savedCar);
    }

    public List<CarResponseDto> findAll() {
        return carRepository.findAll()
                .stream()
                .map(carMapper::toResponseDto)
                .toList();
    }

    public CarResponseDto findById(Long id) {
        Car carFromRepo = carRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find car by id: " + id)
        );

        return carMapper.toResponseDto(carFromRepo);
    }

    public void deleteById(Long id) {
        Car carFromRepo = carRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find car by id: " + id)
        );

        scheduleSlotService.deleteSlotsByCarId(id);

        carRepository.delete(carFromRepo);
    }

    public CarResponseDto updateById(Long id, CreateCarRequestDto requestDto) {
        Car carFromRepo = carRepository.findById(id).orElseThrow(
                () -> new EntityNotFoundException("Can't find car by id: " + id)
        );

        // an unchanged name is not checked: duplicates created before this check must stay editable
        if (!carFromRepo.getName().equalsIgnoreCase(requestDto.getName())
                && carRepository.existsByNameIgnoreCaseAndIdNot(requestDto.getName(), id)) {
            throw new ConflictException("Car with name '" + requestDto.getName() + "' already exists!");
        }

        carFromRepo.setName(requestDto.getName());
        carFromRepo.setLessonPrice(requestDto.getLessonPrice());

        Car updatedCar = carRepository.save(carFromRepo);

        return carMapper.toResponseDto(updatedCar);
    }
}
